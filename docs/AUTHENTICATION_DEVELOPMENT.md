# MVP Google authentication development setup

This runbook configures the practical Setry authentication boundary and the optional
Friends-ready account foundation.

Google sign-in is required only for cost-bearing AI interpretation and receipt parsing.
Manual entry, expense save/share, and guest access remain anonymous and D1-backed. The
development Worker keeps those routes independent of Neon, Hyperdrive, R2, a profile, a
username, or an email link. The optional Account setup flow uses the existing Neon Hyperdrive
and private R2 bucket; failures in those resources must not affect the expense routes.

Before activation, the Android Account screen may show the display name, email, and HTTPS photo
from the active Google-backed Firebase session. Email and the external photo URL remain
presentation-only. Activation sends only the user-confirmed display name and username, legal
versions, and a photo-import consent boolean. The Worker derives the Firebase principal and
optional Google photo source from verified claims.

Do not commit `google-services.json`, Firebase tokens, App Check debug tokens, service-account
credentials, Cloudflare API tokens, OpenAI keys, signing keys, or database URLs.

## 1. Know the active environment contract

| Environment | Application ID | Firebase file | App Check |
| --- | --- | --- | --- |
| Development | `com.dps.setry.dev` | `app/src/dev/google-services.json` | Debug provider |
| Staging | `com.dps.setry.staging` | `app/src/staging/google-services.json` | Play Integrity |
| Production | `com.dps.setry` | `app/src/prod/google-services.json` | Play Integrity |

The development defaults are:

```text
Firebase project: `<setry-dev-firebase-project-id>`
Worker: https://setry-worker.danyaplaksyvy.workers.dev
Google support email: danyloplaksyvyi@gmail.com
```

These cost-bearing routes require Google authentication but not a Setry account:

```http
POST /v2/ai/jobs
POST /v2/receipts/parse
```

These optional account routes additionally require `ACCOUNT_FOUNDATION_ENABLED`, Hyperdrive,
and, for avatar operations, private R2:

```http
GET    /v2/account
POST   /v2/account/bootstrap
GET    /v2/profile
PATCH  /v2/profile
GET    /v2/usernames/:username/availability
GET    /v2/profile/avatar
POST   /v2/profile/avatar/google-import
DELETE /v2/profile/avatar
DELETE /v2/account
POST   /v2/account/deletion/cancel
```

The following routes stay anonymous:

```http
POST /v1/expenses
GET /v1/expenses/:shareId
POST /e/:shareId/access
GET /e/:shareId
```

The old anonymous AI and receipt routes are controlled separately with
`ALLOW_ANONYMOUS_AI_RECEIPT`. A new environment starts with it `true`; the verified development
environment now uses `false` after both authenticated routes passed on the registered Samsung.

## 2. Verify local prerequisites

From the repository root:

```shell
./gradlew --version
adb version
node --version
npm --version
cd backend
npm ci
npx wrangler --version
cd ..
```

Use JDK 17 or newer to run Gradle. The app emits Java 11-compatible bytecode.

## 3. Configure Firebase Google sign-in

### 3.1 Register the development Android app

1. Open the [Firebase console](https://console.firebase.google.com/).
2. Select the provisioned Setry development Firebase project.
3. Open **Project settings > General > Your apps**.
4. Ensure an Android app exists with package name `com.dps.setry.dev`.
5. Give it a clear nickname such as `Setry Android Dev`.

Generate the local debug signing fingerprints:

```shell
./gradlew signingReport
```

Under the `devDebug` variant, copy both the SHA-1 and SHA-256 values. In Firebase:

1. Open the `com.dps.setry.dev` Android app.
2. Choose **Add fingerprint**.
3. Add SHA-1.
4. Add SHA-256.
5. Save.

Every CI or developer keystore has different fingerprints and must be registered separately.

### 3.2 Download the Android configuration

In the same Firebase Android app:

1. Choose **Download google-services.json**.
2. Place the file at:

   ```text
   app/src/dev/google-services.json
   ```

3. Confirm the package:

   ```shell
   rg '"package_name": "com.dps.setry.dev"' app/src/dev/google-services.json
   ```

4. Confirm Git ignores it:

   ```shell
   git check-ignore -v app/src/dev/google-services.json
   ```

Never move the development file into the production source set.

### 3.3 Enable the Google provider

1. Open **Firebase Authentication > Sign-in method**.
2. Enable **Google**.
3. Set the public support email to `danyloplaksyvyi@gmail.com`.
4. Save.

Email/password and email-link providers are not required for this MVP.

### 3.4 Configure the web OAuth client ID

1. In the same Google Cloud project, open **APIs & Services > Credentials**.
2. Locate the OAuth 2.0 client whose type is **Web application**.
3. Copy the client ID ending in `.apps.googleusercontent.com`.
4. Add it to the user-level Gradle properties file:

   ```properties
   # ~/.gradle/gradle.properties
   SETRY_DEV_AUTH_WEB_CLIENT_ID=<WEB_CLIENT_ID>.apps.googleusercontent.com
   ```

Do not use the Android OAuth client ID and do not put an OAuth client secret in the app.

Verify that Gradle sees the setup without printing the value:

```shell
./gradlew :app:assembleDevDebug
```

## 4. Register the Samsung App Check debug token

The `devDebug` flavor installs Firebase App Check's debug provider. A development device must
be registered before App Check enforcement can succeed.

1. Connect and unlock the Samsung device.
2. Confirm its serial:

   ```shell
   adb devices
   ```

3. Install and launch the app:

   ```shell
   ./gradlew :app:installDevDebug
   adb -s RZGL605GP9H shell monkey -p com.dps.setry.dev 1
   ```

4. Clear Logcat and reproduce one protected action:

   ```shell
   adb -s RZGL605GP9H logcat -c
   adb -s RZGL605GP9H logcat -s DebugAppCheckProvider
   ```

5. Copy only the debug token printed by `DebugAppCheckProvider`.
6. In Firebase, open **App Check > Apps > com.dps.setry.dev**.
7. Open the overflow menu and choose **Manage debug tokens**.
8. Add a descriptive name such as `Samsung SM-A175F dev`.
9. Paste the token and save.
10. Force-stop and relaunch the app:

    ```shell
    adb -s RZGL605GP9H shell am force-stop com.dps.setry.dev
    adb -s RZGL605GP9H shell monkey -p com.dps.setry.dev 1
    ```

Debug tokens are credentials. Do not paste one into an issue, commit, screenshot, or QA
report.

## 5. Configure the development Worker

Install Worker dependencies:

```shell
cd backend
npm ci
```

Set the OpenAI secret if it is not already present:

```shell
npx wrangler secret put OPENAI_API_KEY
```

The public development values in `backend/wrangler.toml` after the verified rollout are:

```toml
[vars]
PUBLIC_BASE_URL = "https://setry-worker.danyaplaksyvy.workers.dev"
ALLOW_ANONYMOUS_AI_RECEIPT = "false"
APP_CHECK_ENFORCED = "true"
FIREBASE_PROJECT_ID = "<setry-dev-firebase-project-id>"
APP_CHECK_AUDIENCE = "projects/<setry-dev-firebase-project-number>"
APP_CHECK_ISSUER = "https://firebaseappcheck.googleapis.com/<setry-dev-firebase-project-number>"
```

The Worker always needs a Setry development D1 database through the `EXPENSES_DB` binding. Account
routes use Setry development resources through the `HYPERDRIVE` and `PROFILE_AVATARS` bindings.
Do not attach legacy EvenUp resources. The router dispatches AI and receipt requests before
account resolution, so a missing account binding cannot break those routes.

### 5.1 Prepare the Setry PostgreSQL account database

Create or confirm an isolated `setry-dev` Neon project and database. Never reuse the legacy EvenUp
database. Obtain its direct, unpooled TLS URL from the Neon console. Keep it only in the shell or a
password manager; never add it to Gradle, `wrangler.toml`, or Git.

Apply migrations in order with the migrator owner:

```shell
psql "$SETRY_DEV_MIGRATOR_URL" -v ON_ERROR_STOP=1 \
  -f backend/postgres-migrations/0001_accounts.sql
psql "$SETRY_DEV_MIGRATOR_URL" -v ON_ERROR_STOP=1 \
  -f backend/postgres-migrations/0002_friends_ready_accounts.sql
psql "$SETRY_DEV_MIGRATOR_URL" -v ON_ERROR_STOP=1 \
  -f backend/postgres-migrations/0003_social_and_v2_expenses.sql
```

Apply the complete chain a second time to verify idempotence in development:

```shell
psql "$SETRY_DEV_MIGRATOR_URL" -v ON_ERROR_STOP=1 \
  -f backend/postgres-migrations/0001_accounts.sql
psql "$SETRY_DEV_MIGRATOR_URL" -v ON_ERROR_STOP=1 \
  -f backend/postgres-migrations/0002_friends_ready_accounts.sql
psql "$SETRY_DEV_MIGRATOR_URL" -v ON_ERROR_STOP=1 \
  -f backend/postgres-migrations/0003_social_and_v2_expenses.sql
```

Confirm the runtime role exists and has table DML but no schema-owner privileges:

```shell
psql "$SETRY_DEV_MIGRATOR_URL" -c '\du setry_dev_worker'
psql "$SETRY_DEV_MIGRATOR_URL" -c '\dp public.*'
```

For automated empty/prior-schema checks, point only at a disposable PostgreSQL database:

```shell
cd backend
TEST_DATABASE_URL="$DISPOSABLE_POSTGRES_URL" MIGRATION_TEST_ACK=1 npm test
```

`MIGRATION_TEST_ACK=1` is a deliberate safety switch because the test creates and drops its own
temporary schemas.

### 5.2 Verify Setry Cloudflare account bindings

The development configuration requires:

```text
Hyperdrive: setry-dev-accounts
Hyperdrive ID: `<setry-dev-hyperdrive-id>`
Private R2 bucket: setry-dev-profile-avatars (EU jurisdiction)
```

In Cloudflare, confirm Hyperdrive uses Neon’s direct unpooled TLS connection and the
`setry_dev_worker` role. Confirm the bucket has no public `r2.dev` domain. The checked-in
binding names must remain exactly `HYPERDRIVE` and `PROFILE_AVATARS`.

### 5.3 Configure Firebase administrative access for sensitive operations

Account deletion and cancellation perform a live Firebase disabled/revocation check. Scheduled
deletion revokes refresh tokens and eventually deletes the Firebase user. Create a dedicated
Google service account with only the Firebase Authentication administrative permission needed
for Identity Toolkit account lookup/update/delete, then store its values as encrypted Worker
secrets:

```shell
cd backend
npx wrangler secret put FIREBASE_SERVICE_ACCOUNT_EMAIL
npx wrangler secret put FIREBASE_SERVICE_ACCOUNT_PRIVATE_KEY
```

Paste the full PEM private key when prompted. Never write the key to a repository file. If
either secret is missing, ordinary account reads/edits still work, but deletion and cancellation
return `503 REVOCATION_CHECK_UNAVAILABLE` instead of weakening the sensitive-operation check.

### 5.4 Configure legal versions and feature rollout

The Android flavor and Worker must use identical Terms and Privacy version identifiers. The
development URLs must resolve to reviewed documents before enabling setup for testers.
Staging/production stay disabled until they have isolated database/bucket resources and approved
legal documents.

Deploy additively in this order:

1. Apply both PostgreSQL migrations and verify runtime grants.
2. Verify Hyperdrive and private R2.
3. Add the two Firebase service-account secrets.
4. Deploy account routes with `ACCOUNT_FOUNDATION_ENABLED = "false"` and smoke-test AI/receipt.
5. Set the flag to `"true"`, deploy again, and test `/v2/account` from a registered dev client.
6. Install the matching `devDebug` Android build and complete Account setup.

Never enable staging or production merely by copying development bindings.

The checked-in safe default is disabled in both the Android dev flavor and Worker. After all
steps above pass, enable the local Android setup surface with:

```properties
# ~/.gradle/gradle.properties
SETRY_DEV_ACCOUNT_FOUNDATION_ENABLED=true
```

Then change the development Worker variable to `ACCOUNT_FOUNDATION_ENABLED = "true"` in the
same reviewed rollout commit. Do not commit the user-level Gradle properties file.

The custom development domain is not provisioned yet, so the checked-in development fallback uses
the current Worker hostname. Override it only when validating another development deployment:

```properties
# ~/.gradle/gradle.properties
SETRY_DEV_WORKER_BASE_URL=https://<alternate-setry-worker-subdomain>.workers.dev
```

Do not use this override for staging or production. Keep the value free of a trailing slash.

Validate before deploying:

```shell
npm test
npm run typecheck
npx wrangler deploy --dry-run
```

Deploy:

```shell
npx wrangler deploy
```

Smoke-test public routing:

```shell
curl -i https://setry-worker.danyaplaksyvy.workers.dev/health
curl -i -X POST https://setry-worker.danyaplaksyvy.workers.dev/v2/ai/jobs \
  -H 'Content-Type: application/json' \
  --data '{}'
```

Expected:

- `/health` returns `200`.
- With enforcement enabled, `/v2/ai/jobs` without App Check returns
  `403 APP_CHECK_REQUIRED`, not `404`.
- In observation mode, a request with App Check but no Firebase bearer returns
  `401 AUTH_REQUIRED`.
- The error JSON includes a `requestId`.
- Unauthenticated `/v2/account` is rejected at the Firebase/App Check boundary without querying
  PostgreSQL.
- A Google-authenticated user with no profile receives `ACTIVATION_REQUIRED` from `/v2/account`.

## 6. Validate authentication on the Samsung

Install a fresh development build:

```shell
./gradlew :app:installDevDebug
adb -s RZGL605GP9H shell am force-stop com.dps.setry.dev
adb -s RZGL605GP9H shell monkey -p com.dps.setry.dev 1
```

Test in this order:

1. Confirm New Expense opens without an account screen.
2. Open **Account** and confirm its signed-out state says manual creation and sharing remain
   available.
3. Tap **Continue with Google** and confirm the chooser opens only after that explicit action.
4. Cancel the chooser and confirm Account stays open without an error.
5. Sign in and confirm Account updates in place.
6. Visually confirm the active Google display name, optional email, and photo or deterministic
   initial fallback. Do not record those values in QA notes.
7. Confirm the capability rows show AI and receipt as **Enabled** and shared links as
   **Available without sign-in**.
8. Open sign-out, cancel its confirmation, and confirm the session remains signed in.
9. Confirm sign-out and verify Account stays open in its signed-out state.
10. Return to New Expense, enter an AI description, and tap send.
11. Confirm **Sign in to organize this expense** opens, cancel, and verify the draft remains.
12. Retry, complete Google sign-in, and confirm AI resumes exactly once.
13. Sign out, tap Scan receipt, and confirm **Sign in to scan receipts** opens.
14. Complete sign-in and confirm Receipt Scan opens directly.
15. Sign out and create/save/share a manual expense.
16. Confirm manual save succeeds while signed out.

For offline photo fallback, disable network only after the Firebase session is established,
reopen Account, and confirm the deterministic initial remains visible. Restore connectivity
immediately after the check.

Capture privacy-safe diagnostics:

```shell
adb -s RZGL605GP9H logcat -c
adb -s RZGL605GP9H logcat \
  -s SetryAuth SetryAuthNetwork WorkerReceiptRepository
```

Allowed diagnostic fields are request ID, route, HTTP status, stable error code, whether ID
and App Check tokens were acquired, whether a forced refresh happened, provider category, and
boolean email-verification state. Tokens, UID, email, display name, expense text, and receipt
content must never appear.

Also inspect recent logs for identity-like values without printing them:

```shell
adb -s RZGL605GP9H logcat -d -s SetryAuth SetryAuthNetwork \
  | rg -i '@|display.?name|photo.?url|googleusercontent'
```

Expected output is empty. Never paste unredacted third-party Firebase debug logs into the QA
report because SDK debug messages can contain a Firebase UID.

## 7. Close the old anonymous AI routes

Do this only after both authenticated AI and receipt requests succeed on the Samsung:

1. Change:

   ```toml
   ALLOW_ANONYMOUS_AI_RECEIPT = "false"
   ```

2. Deploy the Worker.
3. Confirm:
   - `POST /v1/expenses/interpret` returns `401 AUTHENTICATED_V2_REQUIRED`.
   - `POST /v1/receipts/parse` returns `401 AUTHENTICATED_V2_REQUIRED`.
   - `POST /v1/expenses` is not blocked by that policy.
   - Authenticated `/v2/ai/jobs` and `/v2/receipts/parse` still succeed.

Do not use one switch that blocks `/v1/expenses`; manual save/share must remain available.

## 8. Enable App Check enforcement

Leave `APP_CHECK_ENFORCED = "false"` while diagnosing. Observation mode verifies an assertion
when present and logs only validity booleans, but does not reject a missing or invalid
assertion.

After registered Samsung requests succeed:

1. Change `APP_CHECK_ENFORCED` to `"true"`.
2. Deploy.
3. Repeat authenticated AI and receipt tests.
4. Confirm registered clients succeed.
5. Confirm a missing assertion returns `403 APP_CHECK_REQUIRED`.
6. If registered clients fail, immediately restore `"false"`, deploy, and inspect request IDs.

Android retries one time with a forced Firebase ID-token refresh after `401`. It never retries
`403` automatically.

## 9. Troubleshooting

### `401 AUTH_REQUIRED`

- The Authorization header was missing.
- Firebase sign-in was cancelled or failed.
- The local Firebase session was signed out.

Sign in again and compare the Android and Worker request IDs.

### `401 INVALID_TOKEN`

- Firebase project ID, issuer, or audience does not match.
- The token expired.
- The signing key ID is unknown.

Confirm `FIREBASE_PROJECT_ID` and the `google-services.json` project.

### `403 APP_CHECK_REQUIRED` or `INVALID_APP_CHECK_TOKEN`

- App Check enforcement is on.
- The debug token is missing or registered under the wrong Firebase Android app.
- The installed app has a different application ID or signing configuration.

Confirm `com.dps.setry.dev`, re-register the current debug token, then retry. Neon cannot
cause this response because App Check and Firebase verification happen before any data access.

### Google chooser does not open

- Confirm `SETRY_DEV_AUTH_WEB_CLIENT_ID` is a web client ID.
- Confirm SHA-1 and SHA-256 are registered.
- Confirm the device has Google Play services and at least one Google account.
- Re-download `google-services.json` after Firebase configuration changes.

### AI or receipt returns `404`

The deployed Worker is older than the Android client. Deploy the Worker and confirm the v2
unauthenticated smoke test returns `401`, not `404`.

## 10. Friends-ready account smoke test

Use a development identity and synthetic profile values only:

1. Verify AI and receipt both return `200` before account activation.
2. Open Account and select **Set up Setry profile**.
3. Confirm username validation rejects uppercase input, consecutive underscores, invalid ends,
   and values outside 3–24 characters.
4. Accept the configured Terms and Privacy versions and activate once.
5. Sign out/in and verify `/v2/account` returns the same internal UUID.
6. If photo consent was selected, wait for the scheduled Worker, then verify the Account screen
   loads the private `/v2/profile/avatar` response with `Cache-Control: private, no-store`.
7. Remove the photo and confirm initials are shown.
8. Change the username, then verify the previous username is unavailable for 30 days.
9. Repeat with a second Google identity and confirm a distinct UUID and no cached-profile bleed.
10. Test deletion/cancellation only with a designated disposable development identity.

The 14-day final erasure path should use an injected clock or disposable environment; do not
wait for or accelerate deletion of a real tester account.

## 11. Current production boundary

Neon, Hyperdrive, and R2 are active only for explicitly activated Setry accounts. AI/receipt,
anonymous manual save/share, health, and guest routes remain independent. Friends and linked v2
expenses are implemented behind their dedicated rollout flags; contacts, groups, history, email
links, and subscriptions remain deferred. Do not add paid replacement resources as part of
authentication setup.

## 12. App Check registration order for Friends QA

App Check debug tokens belong to one app installation. Connected instrumentation may clear app
data, producing a different token. Use this order for every final development pass:

1. Run all connected tests on the Samsung and Google Play emulator.
2. Install the final development APK on both targets.
3. Trigger one protected account request on each installation.
4. Read the new token locally without copying it into source, chat, screenshots, or QA artifacts.
5. Register each token in the `setry-dev` Firebase Android app through the authenticated Firebase
   console.
6. Tap Retry in Friends. Do not sign in with Google again.
7. Confirm the safe diagnostic changes from `APP_ATTESTATION` to a Ready or activation-required
   account state and that `/v2/account` and `/v2/friends` return `200` for an active profile.

If a later connected run rotates a token, repeat steps 2–7. Never commit or log the raw token.
