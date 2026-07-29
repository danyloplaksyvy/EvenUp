# MVP Google authentication development setup

This runbook configures the practical EvenUp MVP authentication boundary.

Google sign-in is required only for cost-bearing AI interpretation and receipt parsing.
Manual entry, expense save/share, and guest access remain anonymous and D1-backed. The
development Worker does not require Neon, Hyperdrive, R2, a profile, a username, or an email
link.

The Android Account screen may show the display name, email, and HTTPS photo from the active
Google-backed Firebase session. These fields are presentation-only: the app does not persist
them and does not send them to the Worker or D1.

Do not commit `google-services.json`, Firebase tokens, App Check debug tokens, service-account
credentials, Cloudflare API tokens, OpenAI keys, signing keys, or database URLs.

## 1. Know the active environment contract

| Environment | Application ID | Firebase file | App Check |
| --- | --- | --- | --- |
| Development | `com.dps.evenup.dev` | `app/src/dev/google-services.json` | Debug provider |
| Staging | `com.dps.evenup.staging` | `app/src/staging/google-services.json` | Play Integrity |
| Production | `com.dps.evenup` | `app/src/prod/google-services.json` | Play Integrity |

The development defaults are:

```text
Firebase project: evenup-dev-1eb20
Worker: https://evenup-worker.danyaplaksyvy.workers.dev
Google support email: danyloplaksyvyi@gmail.com
```

Only these authenticated routes are active:

```http
POST /v2/ai/jobs
POST /v2/receipts/parse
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
2. Select `evenup-dev-1eb20`.
3. Open **Project settings > General > Your apps**.
4. Ensure an Android app exists with package name `com.dps.evenup.dev`.
5. Give it a clear nickname such as `EvenUp Android Dev`.

Generate the local debug signing fingerprints:

```shell
./gradlew signingReport
```

Under the `devDebug` variant, copy both the SHA-1 and SHA-256 values. In Firebase:

1. Open the `com.dps.evenup.dev` Android app.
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
   rg '"package_name": "com.dps.evenup.dev"' app/src/dev/google-services.json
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
   EVENUP_DEV_AUTH_WEB_CLIENT_ID=<WEB_CLIENT_ID>.apps.googleusercontent.com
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
   adb -s RZGL605GP9H shell monkey -p com.dps.evenup.dev 1
   ```

4. Clear Logcat and reproduce one protected action:

   ```shell
   adb -s RZGL605GP9H logcat -c
   adb -s RZGL605GP9H logcat -s DebugAppCheckProvider
   ```

5. Copy only the debug token printed by `DebugAppCheckProvider`.
6. In Firebase, open **App Check > Apps > com.dps.evenup.dev**.
7. Open the overflow menu and choose **Manage debug tokens**.
8. Add a descriptive name such as `Samsung SM-A175F dev`.
9. Paste the token and save.
10. Force-stop and relaunch the app:

    ```shell
    adb -s RZGL605GP9H shell am force-stop com.dps.evenup.dev
    adb -s RZGL605GP9H shell monkey -p com.dps.evenup.dev 1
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
PUBLIC_BASE_URL = "https://evenup-worker.danyaplaksyvy.workers.dev"
ALLOW_ANONYMOUS_AI_RECEIPT = "false"
APP_CHECK_ENFORCED = "true"
FIREBASE_PROJECT_ID = "evenup-dev-1eb20"
APP_CHECK_AUDIENCE = "projects/683778007360"
APP_CHECK_ISSUER = "https://firebaseappcheck.googleapis.com/683778007360"
```

The Worker needs the existing `EXPENSES_DB` D1 binding. It does not need a Hyperdrive or R2
binding for this MVP.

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
curl -i https://evenup-worker.danyaplaksyvy.workers.dev/health
curl -i -X POST https://evenup-worker.danyaplaksyvy.workers.dev/v2/ai/jobs \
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

## 6. Validate authentication on the Samsung

Install a fresh development build:

```shell
./gradlew :app:installDevDebug
adb -s RZGL605GP9H shell am force-stop com.dps.evenup.dev
adb -s RZGL605GP9H shell monkey -p com.dps.evenup.dev 1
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
  -s EvenUpAuth EvenUpAuthNetwork WorkerReceiptRepository
```

Allowed diagnostic fields are request ID, route, HTTP status, stable error code, whether ID
and App Check tokens were acquired, whether a forced refresh happened, provider category, and
boolean email-verification state. Tokens, UID, email, display name, expense text, and receipt
content must never appear.

Also inspect recent logs for identity-like values without printing them:

```shell
adb -s RZGL605GP9H logcat -d -s EvenUpAuth EvenUpAuthNetwork \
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

Confirm `com.dps.evenup.dev`, re-register the current debug token, then retry. Neon cannot
cause this response because App Check and Firebase verification happen before any data access.

### Google chooser does not open

- Confirm `EVENUP_DEV_AUTH_WEB_CLIENT_ID` is a web client ID.
- Confirm SHA-1 and SHA-256 are registered.
- Confirm the device has Google Play services and at least one Google account.
- Re-download `google-services.json` after Firebase configuration changes.

### AI or receipt returns `404`

The deployed Worker is older than the Android client. Deploy the Worker and confirm the v2
unauthenticated smoke test returns `401`, not `404`.

## 10. Deferred production resources

The existing Neon project, Hyperdrive configuration, private avatar R2 bucket, PostgreSQL
migration, and production architecture remain available for a later account/profile release.
They are not bound to or queried by the MVP Worker. Do not delete those cloud resources as
part of this setup, and do not add new paid resources for MVP authentication.
