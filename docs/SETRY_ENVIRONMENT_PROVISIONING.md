# Setry environment provisioning

This repository uses a pre-release hard cut from EvenUp to Setry. No Android application,
Firebase identity, Cloudflare data, cookie, or installed-draft migration is provided. Provision
new Setry resources before enabling authentication or deploying a Worker.

## Environment contract

| Environment | Android application ID | API origin |
| --- | --- | --- |
| Development | `com.dps.setry.dev` | `https://setry-worker.danyaplaksyvy.workers.dev` |
| Staging | `com.dps.setry.staging` | `https://staging-api.setry.app` |
| Production | `com.dps.setry` | `https://api.setry.app` |

The production contract remains `https://setry.app/e/{shareId}` for guest shares and
`https://setry.app/i/{token}` for Friends invitations. Until that domain exists, development
shares and invitation landing pages use the Worker origin. The development Android flavor also
associates invitation App Links with `setry-worker.danyaplaksyvy.workers.dev`; staging and
production keep `setry.app` and are not verified until that domain exists.

## Firebase and Android

1. Create separate Setry Firebase projects for development, staging, and production.
2. Register the matching Android application ID in each project and configure Google sign-in.
3. Add every development/CI/release signing SHA-1 and SHA-256 fingerprint.
4. Configure App Check with Debug for development and Play Integrity for staging/production.
5. Place each downloaded file at `app/src/<environment>/google-services.json`; these files are
   ignored and must never be committed.
6. Supply OAuth client IDs through `SETRY_DEV_AUTH_WEB_CLIENT_ID`,
   `SETRY_STAGING_AUTH_WEB_CLIENT_ID`, and `SETRY_PROD_AUTH_WEB_CLIENT_ID` Gradle properties.
7. Replace the placeholder project in `.firebaserc` only in an authenticated local/CI context.

The Gradle build verifies the package name inside `google-services.json`; stale EvenUp files are
ignored rather than attached to a Setry build.

## Cloudflare and PostgreSQL

Provision separate resources per environment:

- Worker: `setry-worker` (with environment-specific deployments or names);
- D1: `setry-<env>-expenses` for anonymous v1 expenses;
- EU PostgreSQL plus Hyperdrive: `setry-<env>-accounts`;
- private EU R2 bucket: `setry-<env>-profile-avatars`;
- DNS for the API origins above.

Replace the zero/placeholder Firebase project number, Hyperdrive ID, and D1 database ID in the
environment-specific Wrangler configuration after provisioning. Keep binding names
`EXPENSES_DB`, `HYPERDRIVE`, and `PROFILE_AVATARS` unchanged. Put database URLs, Firebase service
account values, OpenAI keys, and Cloudflare credentials in platform secret stores only.

Worker variables for the Friends vertical slice:

| Variable | Development default | Staging/production rollout |
| --- | --- | --- |
| `ACCOUNT_FOUNDATION_ENABLED` | `true` | `false` until account gates pass |
| `FRIENDS_ENABLED` | `true` | `false` until social gates pass |
| `V2_EXPENSES_ENABLED` | `true` | `false` until linked-expense gates pass |
| `FRIEND_SAFETY_LIMIT` | `2000` | `2000` |
| `FRIEND_SEARCHES_PER_MINUTE` | `30` | `30` |
| `FRIEND_REQUESTS_PER_DAY` | `20` | `20` |
| `FRIEND_INVITES_PER_DAY` | `10` | `10` |
| `PUBLIC_WEB_BASE_URL` | current `workers.dev` origin until the domain exists | `https://setry.app` |
| `ANDROID_APP_LINKS_PACKAGE_NAME` | `com.dps.setry.dev` | matching environment application ID |
| `ANDROID_APP_LINKS_SHA256_CERT_FINGERPRINTS` | development signing SHA-256 fingerprint | release signing SHA-256 fingerprint(s) |

Missing feature flags are treated as disabled. The checked-in development Wrangler file enables
the three feature flags for local validation only; this branch does not provision or deploy any
external resource.

## Play and App Links

The Worker serves `/.well-known/assetlinks.json` from the two Android variables above and fails
closed when either is missing. It never includes inviter data. Development must set the package to
`com.dps.setry.dev`, use the certificate that signed the installed APK, deploy only the development
Worker, and verify association with:

```shell
adb shell pm verify-app-links --re-verify com.dps.setry.dev
adb shell pm get-app-links com.dps.setry.dev
```

Create the Play application for `com.dps.setry`. Before production Friends invitations are
enabled, serve `https://setry.app/.well-known/assetlinks.json` with the production application ID
and release certificate SHA-256 fingerprint. Keep staging and production unchanged until their
domains and release signing identities are provisioned.

## Safe rollout

- Development account/Friends/v2-expense flags may be enabled after its bindings exist.
- Staging and production flags remain disabled until migrations, authorization tests, App Check,
  and real-device flows pass.
- Never deploy the checked-in zero IDs; Wrangler output must show the provisioned Setry resources.

Validate the repository before provisioning or deployment:

```shell
./gradlew clean assembleDevDebug
cd backend
npm test
npm run typecheck
```

## Manual release gates

Keep staging and production feature flags disabled until all of these checks pass against a
provisioned development or staging environment:

1. On a physical Play-enabled device, sign in with Google and confirm App Check-protected account,
   Friends, and v2 expense requests succeed without using a debug assertion in staging.
2. Use two Setry accounts to send, accept, decline, cancel, remove, block, and unblock; confirm a
   blocked account cannot be discovered and unblocking does not restore the friendship.
3. Create an invitation, open `https://setry.app/i/{token}` on a device without Setry installed,
   install through Play, authenticate, and confirm Install Referrer restores the invitation once.
   Repeat with invalid, expired, consumed, and self-opened invitations.
4. Switch between two accounts on one device and verify no friend, request, block, badge, cursor, or
   last-used data from the previous account is visible offline or after process restart.
5. Save an expense with a linked friend, verify the friend-usage ordering update and passcode-gated
   guest share, then remove or block that friend and confirm the historical expense snapshot is
   unchanged. Also exercise the save-time conversion confirmation when eligibility changes.

Record device model, Android version, app commit, Worker commit, environment, and pass/fail evidence
for each gate. Do not include names, usernames, user IDs, invitation tokens, or expense contents in
the evidence.
