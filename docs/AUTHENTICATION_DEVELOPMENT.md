# Authentication and profile setup

This runbook configures the EvenUp authentication and profile vertical slice for local
development, staging, and production. Complete the development environment first, verify it
end to end, and then repeat the same process with isolated staging and production resources.

Authentication is intentionally inert when a flavor does not have a matching
`google-services.json`. The local expense flow still works, but authentication displays a
configuration error. Do not commit Firebase configuration files, database URLs, Cloudflare
secrets, App Check debug tokens, signing keys, or service-account credentials.

## 1. Understand the environment mapping

Each Android flavor must use its own Firebase project, Worker deployment, PostgreSQL
database/schema, Hyperdrive configuration, and R2 bucket.

| Environment | Android application ID | Firebase configuration | Gradle property prefix | App Check |
| --- | --- | --- | --- | --- |
| Development | `com.dps.evenup.dev` | `app/src/dev/google-services.json` | `EVENUP_DEV_` | Debug provider |
| Staging | `com.dps.evenup.staging` | `app/src/staging/google-services.json` | `EVENUP_STAGING_` | Play Integrity |
| Production | `com.dps.evenup` | `app/src/prod/google-services.json` | `EVENUP_PROD_` | Play Integrity |

The configured Worker URLs and legal document versions are in
`app/build.gradle.kts`. Before using a new deployment, confirm that each flavor's
`WORKER_BASE_URL`, `TERMS_URL`, `PRIVACY_URL`, `TERMS_VERSION`, and `PRIVACY_VERSION`
match that environment.

Development currently defaults to:

```text
Worker: https://evenup-worker.danyaplaksyvy.workers.dev
Firebase project: evenup-dev-1eb20
Email-link host: evenup-dev-1eb20.firebaseapp.com
Terms version: 2026-07-23
Privacy version: 2026-07-23
```

Do not point two environments at the same account database. Account UUIDs, username
reservations, deletion state, and profile data are environment-specific.

## 2. Install prerequisites

Install or confirm:

1. Android Studio with the Android SDK used by the project.
2. JDK 17 or newer available to Gradle. The project emits Java 11-compatible bytecode, but
   the current Gradle/Android toolchain itself requires a newer runtime.
3. An Android emulator with Google Play services for Google sign-in.
4. Node.js and npm for the Worker.
5. PostgreSQL client tools, including `psql`, for migrations.
6. A Cloudflare account with Workers, Hyperdrive, D1, and R2 access.
7. A Firebase/Google Cloud account that can configure Authentication, Hosting, OAuth,
   App Check, and Play Integrity.

From the repository root, verify the local toolchain before configuring external services:

```shell
./gradlew --version
adb version
node --version
npm --version
psql --version
cd backend
npx wrangler --version
npm ci
cd ..
```

Authenticate the Cloudflare CLI:

```shell
cd backend
npx wrangler login
cd ..
```

## 3. Create the development Firebase project

### 3.1 Create and identify the project

1. Create or select the development project in the
   [Firebase console](https://console.firebase.google.com/).
2. Open **Project settings > General**.
3. Record:
   - Project ID, used as Worker `FIREBASE_PROJECT_ID`.
   - Project number, used to construct the App Check audience and issuer.
4. Do not use the staging or production Firebase project for development accounts.

Suggested placeholders used below:

```text
<DEV_FIREBASE_PROJECT_ID>
<DEV_FIREBASE_PROJECT_NUMBER>
<DEV_HOSTING_DOMAIN>
<DEV_WEB_CLIENT_ID>
```

### 3.2 Register the Android app

1. In **Project settings > General > Your apps**, choose **Add app > Android**.
2. Enter package name `com.dps.evenup.dev`.
3. Use a recognizable nickname such as `EvenUp Android Dev`.
4. Do not add the production package name to this registration.

Generate the local debug certificate fingerprints:

```shell
./gradlew signingReport
```

In the `devDebug` section, copy both the SHA-1 and SHA-256 fingerprints. Add them to the
development Android app in **Project settings > General > Your apps > SHA certificate
fingerprints**.

If CI signs debug builds with a different keystore, run `signingReport` in CI or obtain that
keystore's fingerprints and register them separately. Release builds require the fingerprints
of the real upload/app-signing certificates, not the local debug certificate.

Download the Firebase Android configuration and place it here:

```text
app/src/dev/google-services.json
```

Check that the downloaded file contains the exact package:

```shell
rg '"package_name": "com.dps.evenup.dev"' app/src/dev/google-services.json
```

The file is already ignored by Git. Confirm it will not be committed:

```shell
git check-ignore -v app/src/dev/google-services.json
```

### 3.3 Enable Google sign-in

1. Open **Firebase console > Authentication > Sign-in method**.
2. Enable **Google**.
3. Select the support email and save.
4. Open **Google Cloud console > APIs & Services > Credentials** for the same project.
5. Locate or create an OAuth 2.0 client of type **Web application**.
6. Record its client ID ending in `.apps.googleusercontent.com`.

The Android implementation passes a server/web client ID to Credential Manager. Do not use
the Android OAuth client ID for `EVENUP_DEV_AUTH_WEB_CLIENT_ID`.

Add the value to the user-level Gradle properties file:

```properties
# ~/.gradle/gradle.properties
EVENUP_DEV_AUTH_WEB_CLIENT_ID=<DEV_WEB_CLIENT_ID>
```

This client ID is not a client secret, but keeping environment configuration outside the
repository prevents accidental cross-environment builds. Never add an OAuth client secret to
the Android app.

### 3.4 Enable passwordless email-link sign-in

1. Open **Firebase console > Authentication > Sign-in method**.
2. Enable the **Email/Password** provider.
3. In the same provider, enable **Email link (passwordless sign-in)**.
4. Save.
5. Keep email enumeration protection enabled.

EvenUp uses Firebase Hosting links and Firebase Auth Android SDK 23.2 or newer. It does not use
the retired Firebase Dynamic Links service.

### 3.5 Configure the Firebase Hosting link domain

1. Open **Firebase console > Hosting**.
2. Initialize the default Hosting site if it has not been created.
3. Record the default domain, normally
   `<DEV_FIREBASE_PROJECT_ID>.firebaseapp.com`.
4. Alternatively, connect a dedicated custom domain and wait until its TLS state is
   **Connected**.
5. In **Authentication > Settings > Authorized domains**, ensure the selected Hosting domain
   is present.

Add the domain only, without `https://`, a path, or a trailing slash:

```properties
# ~/.gradle/gradle.properties
EVENUP_DEV_AUTH_LINK_DOMAIN=<DEV_HOSTING_DOMAIN>
```

The app constructs this exact continuation URL:

```text
https://<DEV_HOSTING_DOMAIN>/__/auth/links
```

The Android manifest only claims that narrow path. Do not broaden it to the whole domain.
When using a custom Hosting domain, configure it in Firebase Authentication as the link
domain as well as an authorized domain.

The development repository includes a minimal `firebase.json`, `.firebaserc`, and
`firebase-hosting/index.html`. Its `appAssociation: "AUTO"` setting instructs Firebase
Hosting to generate the Digital Asset Links response from the Android apps and signing
certificates registered in Firebase. After registering the development app's SHA-256
certificate, deploy the default site from the repository root:

```shell
firebase login
firebase use evenup-dev-1eb20
firebase deploy --only hosting
```

Do not replace `appAssociation: "AUTO"` with a hand-maintained certificate fingerprint.
Register every allowed signing certificate in **Project settings > Your apps** instead,
then redeploy Hosting. This keeps debug, CI, and future Play App Signing certificates
synchronized through Firebase.

### 3.6 Verify the Android App Link association

Build and install the development app:

```shell
./gradlew installDevDebug
```

Ensure the device or emulator has internet access, then reset and request link verification:

```shell
adb shell pm set-app-links --package com.dps.evenup.dev 0 all
adb shell pm verify-app-links --re-verify com.dps.evenup.dev
```

Wait at least 20 seconds, then inspect the result:

```shell
adb shell pm get-app-links com.dps.evenup.dev
```

The selected Hosting domain must report `verified`. If it does not:

1. Confirm the installed package is `com.dps.evenup.dev`.
2. Confirm the SHA-256 of the installed signing certificate is registered in Firebase.
3. Confirm `EVENUP_DEV_AUTH_LINK_DOMAIN` matches the host in the received email link.
4. Confirm the domain serves a valid Digital Asset Links response:

   ```shell
   curl "https://<DEV_HOSTING_DOMAIN>/.well-known/assetlinks.json"
   ```

5. Uninstall/reinstall the app and repeat verification after Firebase configuration has
   propagated.

Test intent routing without consuming a real email link:

```shell
adb shell am start \
  -a android.intent.action.VIEW \
  -c android.intent.category.BROWSABLE \
  -d "https://<DEV_HOSTING_DOMAIN>/__/auth/links"
```

This should open EvenUp's email-link completion screen. A fabricated URL cannot complete
authentication; use a real email for the E2E test in section 10.

## 4. Configure Firebase App Check

### 4.1 Register the Android apps

Open **Firebase console > App Check > Apps**.

- Register the development app. It uses the debug provider in `dev` builds.
- Register staging and production with Play Integrity and their release SHA-256 fingerprints.
- In Google Play Console, link the Play Integrity API to the same Google Cloud project used
  by that Firebase environment.

Do not enable enforcement yet. First deploy the client, validate accepted-request metrics, and
then enable enforcement in a separate rollout step.

### 4.2 Register a local debug token

1. Start the `devDebug` app on an emulator.
2. Trigger an authenticated network action.
3. Find the token in Logcat:

   ```shell
   adb logcat -s DebugAppCheckProvider
   ```

4. In **Firebase console > App Check > Apps**, open the development app's overflow menu.
5. Choose **Manage debug tokens** and register the emitted token.
6. Give it a name tied to the developer or CI environment.

Treat this debug token as a secret. Never commit it, paste it into issue trackers, or use the
debug provider in staging or production. Revoke it immediately if exposed.

For CI, create a separate Firebase App Check debug token, store it in the CI secret manager,
and expose it only to the instrumented-test job. Do not reuse a developer's local token.

### 4.3 Configure Worker App Check claims

The Worker performs direct JWT verification. Set:

```text
APP_CHECK_AUDIENCE=projects/<DEV_FIREBASE_PROJECT_NUMBER>
APP_CHECK_ISSUER=https://firebaseappcheck.googleapis.com/<DEV_FIREBASE_PROJECT_NUMBER>
```

Keep this setting during initial bring-up:

```text
APP_CHECK_ENFORCED=false
```

After debug-token E2E validation succeeds, set it to `true` in development. For staging and
production, validate Play Integrity traffic before enabling enforcement.

## 5. Provision PostgreSQL

Use a supported, TLS-enabled PostgreSQL instance reachable by Cloudflare Hyperdrive. Create a
separate database and runtime role for each environment.

### 5.1 Create roles and database

Run the following as a PostgreSQL administrator, replacing passwords with values from a
secret manager. Do not paste production passwords into shell history:

```sql
CREATE ROLE evenup_dev_migrator LOGIN PASSWORD '<MIGRATOR_PASSWORD>';
CREATE ROLE evenup_dev_worker LOGIN PASSWORD '<WORKER_PASSWORD>';
CREATE DATABASE evenup_dev OWNER evenup_dev_migrator;
```

Connect to `evenup_dev` as the migration role. The initial migration enables `pgcrypto`, so
the migration role must be allowed to create that extension. If the database provider
restricts extension creation, ask its administrator to enable `pgcrypto` first.

### 5.2 Apply the account migration

Store the migration connection URL in a local secret manager or temporary environment
variable:

```shell
export EVENUP_DEV_MIGRATION_DATABASE_URL='postgresql://evenup_dev_migrator:<PASSWORD>@<HOST>:5432/evenup_dev?sslmode=require'
```

Apply the migration from the repository root:

```shell
psql "$EVENUP_DEV_MIGRATION_DATABASE_URL" \
  -v ON_ERROR_STOP=1 \
  -f backend/postgres-migrations/0001_accounts.sql
```

Apply it a second time to verify idempotency:

```shell
psql "$EVENUP_DEV_MIGRATION_DATABASE_URL" \
  -v ON_ERROR_STOP=1 \
  -f backend/postgres-migrations/0001_accounts.sql
```

Inspect the created tables:

```shell
psql "$EVENUP_DEV_MIGRATION_DATABASE_URL" -c '\dt'
```

Expected account tables include:

```text
users
profiles
legal_acceptances
username_reservations
account_deletion_requests
idempotency_records
outbox_events
account_expenses
avatar_upload_intents
```

### 5.3 Grant the Worker least-privilege access

As the migration owner, grant data access to the runtime role:

```sql
GRANT CONNECT ON DATABASE evenup_dev TO evenup_dev_worker;
GRANT USAGE ON SCHEMA public TO evenup_dev_worker;
GRANT SELECT, INSERT, UPDATE, DELETE ON ALL TABLES IN SCHEMA public TO evenup_dev_worker;
ALTER DEFAULT PRIVILEGES FOR ROLE evenup_dev_migrator IN SCHEMA public
    GRANT SELECT, INSERT, UPDATE, DELETE ON TABLES TO evenup_dev_worker;
```

The Worker connection string must use `evenup_dev_worker`, not the migration role or a
database administrator.

### 5.4 Test empty and previous-schema upgrades

Run migration tests only against disposable databases:

1. Create an empty disposable database and apply `0001_accounts.sql`.
2. Apply the migration again to that same database.
3. Restore a sanitized snapshot of the prior schema into a second disposable database.
4. Apply `0001_accounts.sql` and verify that existing rows remain intact.
5. Verify that `account_expenses.legacy_expense_id`, `title`,
   `guest_passcode_hash`, and `guest_passcode_salt` exist and that required backfills are
   non-null.
6. Delete only the disposable test databases after review.

Never run destructive migration tests against development, staging, or production.

## 6. Provision Cloudflare resources

All commands in this section run from `backend`.

### 6.1 Create Hyperdrive

Create Hyperdrive with the Worker runtime-role URL. Prefer the Cloudflare dashboard or a
secret-safe terminal session so the URL is not retained in shell history:

```shell
cd backend
npx wrangler hyperdrive create evenup-dev-accounts \
  --connection-string="postgresql://evenup_dev_worker:<PASSWORD>@<HOST>:5432/evenup_dev?sslmode=require"
```

Record the returned Hyperdrive configuration ID. The Worker binding must be named exactly
`HYPERDRIVE`:

```toml
[[hyperdrive]]
binding = "HYPERDRIVE"
id = "<DEV_HYPERDRIVE_ID>"
```

For local `wrangler dev`, do not put a database URL in a committed Wrangler file. Export:

```shell
export CLOUDFLARE_HYPERDRIVE_LOCAL_CONNECTION_STRING_HYPERDRIVE='postgresql://evenup_dev_worker:<PASSWORD>@<HOST>:5432/evenup_dev?sslmode=require'
```

### 6.2 Create the private avatar bucket

Create and confirm the R2 bucket:

```shell
npx wrangler r2 bucket create evenup-dev-profile-avatars
npx wrangler r2 bucket list
```

Bind it using the exact name `PROFILE_AVATARS`:

```toml
[[r2_buckets]]
binding = "PROFILE_AVATARS"
bucket_name = "evenup-dev-profile-avatars"
```

Keep the bucket private. Profile images are uploaded and read through authenticated Worker
routes; do not enable a public `r2.dev` URL for production.

### 6.3 Confirm the existing D1 binding

The legacy guest-link fallback uses the existing binding:

```toml
[[d1_databases]]
binding = "EXPENSES_DB"
database_name = "evenup-expenses-db"
database_id = "<ENVIRONMENT_D1_DATABASE_ID>"
```

Do not remove it during the v2 rollout. New authenticated shares use PostgreSQL, while guest
reads remain PostgreSQL-first with D1 fallback for existing links.

### 6.4 Configure Worker variables

The development Worker requires:

```toml
[vars]
PUBLIC_BASE_URL = "https://<DEV_WORKER_HOST>"
FIREBASE_PROJECT_ID = "<DEV_FIREBASE_PROJECT_ID>"
RECEIPT_PARSE_AUDIT = "false"
ALLOW_ANONYMOUS_V1_WRITES = "true"
APP_CHECK_ENFORCED = "false"
APP_CHECK_AUDIENCE = "projects/<DEV_FIREBASE_PROJECT_NUMBER>"
APP_CHECK_ISSUER = "https://firebaseappcheck.googleapis.com/<DEV_FIREBASE_PROJECT_NUMBER>"
```

Use environment-specific Wrangler configuration or CI substitution for IDs and public
values. Never put PostgreSQL connection strings into `[vars]`; Hyperdrive stores the origin
credentials.

The following values are secrets and must be set with Wrangler or the CI secret store:

```shell
npx wrangler secret put OPENAI_API_KEY
```

If the existing receipt/expense implementation uses additional OpenAI secrets, configure
them the same way. `OPENAI_RECEIPT_MODEL` and `OPENAI_EXPENSE_MODEL` are non-secret model
configuration and may be set as environment variables.

### 6.5 Preserve the maintenance trigger

Keep this cron trigger:

```toml
[triggers]
crons = ["17 * * * *"]
```

The hourly job:

- copies eligible initial Google avatars into R2;
- finalizes deletion requests after the 14-day recovery period;
- emits `FINAL_ACCOUNT_ERASURE_QUEUED`.

The production environment also needs a privileged outbox consumer that processes
`FINAL_ACCOUNT_ERASURE_QUEUED` and deletes the Firebase identity with Firebase Admin
credentials. Firebase Admin credentials must never be shipped in Android or exposed as
ordinary Worker variables.

## 7. Configure local Worker development

Install dependencies and run the static gates:

```shell
cd backend
npm ci
npm test
npm run typecheck
```

Create `backend/.dev.vars` for local, non-binding variables if needed. The file is ignored by
Git. Example:

```dotenv
FIREBASE_PROJECT_ID=<DEV_FIREBASE_PROJECT_ID>
PUBLIC_BASE_URL=http://localhost:8787
APP_CHECK_ENFORCED=false
APP_CHECK_AUDIENCE=projects/<DEV_FIREBASE_PROJECT_NUMBER>
APP_CHECK_ISSUER=https://firebaseappcheck.googleapis.com/<DEV_FIREBASE_PROJECT_NUMBER>
ALLOW_ANONYMOUS_V1_WRITES=true
OPENAI_API_KEY=<LOCAL_DEVELOPMENT_KEY>
```

Do not put the Hyperdrive URL in `.dev.vars`; use
`CLOUDFLARE_HYPERDRIVE_LOCAL_CONNECTION_STRING_HYPERDRIVE`.

Start the Worker:

```shell
npm run dev
```

In another terminal, verify the public health route:

```shell
curl -i http://localhost:8787/health
```

Verify an authenticated route rejects a missing token:

```shell
curl -i http://localhost:8787/v2/profile
```

The second request should return an authentication error, not account data. Never log or
paste live Firebase ID tokens into shared terminal output.

If the Android emulator must call a Worker running on the host machine, use
`http://10.0.2.2:8787` as the development Worker base URL. The manifest currently permits
cleartext traffic for local development. Do not use HTTP for staging or production.

## 8. Build and run Android

### 8.1 Confirm configuration

The development setup is complete when all of these exist:

```text
app/src/dev/google-services.json
EVENUP_DEV_AUTH_WEB_CLIENT_ID in user/CI Gradle properties
EVENUP_DEV_AUTH_LINK_DOMAIN in user/CI Gradle properties
Firebase SHA-1 and SHA-256 registrations
Firebase Google and email-link providers enabled
Registered App Check debug token
Reachable Worker URL
Applied PostgreSQL migration
HYPERDRIVE and PROFILE_AVATARS bindings
```

Build:

```shell
./gradlew assembleDevDebug
```

Install and launch from Android Studio, or:

```shell
./gradlew installDevDebug
adb shell monkey -p com.dps.evenup.dev 1
```

If authentication still reports that development authentication is not configured:

1. Confirm `app/src/dev/google-services.json` exists before Gradle configuration.
2. Sync Gradle and rebuild the app.
3. Confirm the JSON package is `com.dps.evenup.dev`.
4. Confirm the installed build variant is `devDebug`.

### 8.2 Android Studio configuration

1. Open the repository root in Android Studio.
2. Select the `app` run configuration.
3. Select the `devDebug` build variant.
4. Choose an emulator image that includes Google Play.
5. Sign into a disposable Google test account on the emulator.
6. Keep Logcat token and network output private.

## 9. Deploy development

Before deploying, run:

```shell
./gradlew assembleDevDebug
cd backend
npm test
npm run typecheck
```

Deploy the Worker using the development environment configuration:

```shell
npx wrangler deploy
```

Verify:

```shell
curl -i "https://<DEV_WORKER_HOST>/health"
```

Update the `dev` flavor's `WORKER_BASE_URL` in `app/build.gradle.kts` if the deployed URL is
different, then rebuild the app. `PUBLIC_BASE_URL` must match the externally reachable Worker
origin because avatar upload intents use it to construct upload URLs.

Leave `ALLOW_ANONYMOUS_V1_WRITES=true` during compatibility rollout. Set it to `false` only
after every supported Android build uses authenticated v2 AI, receipt, and expense writes.

## 10. Run the development E2E checklist

Use disposable development accounts and non-sensitive receipt data.

### 10.1 Google authentication

1. Start signed out.
2. Enter a protected action and tap the explicit Google sign-in button.
3. Select an account through Credential Manager.
4. Confirm account bootstrap creates an internal EvenUp UUID.
5. Confirm the profile imports Google name/avatar only on first login.
6. Edit the EvenUp profile, sign out/in, and confirm Google data does not overwrite edits.
7. Sign out and confirm Credential Manager does not silently auto-select an account.

### 10.2 Email-link authentication

Same-device:

1. Enter an email and send the link.
2. Confirm resend is disabled for 60 seconds.
3. Open the email on the same emulator/device.
4. Confirm the `/__/auth/links` URL opens EvenUp and completes sign-in.

Cross-device:

1. Request the link on device A.
2. Open it on device B.
3. Confirm EvenUp requests the original email address.
4. Enter the same email and complete sign-in.
5. Confirm a different email cannot complete the link.

Also test an expired link, duplicate callback, activity recreation, and process recreation.

### 10.3 Protected-action continuation

- **AI:** authenticate from text/voice submission, return to New Expense, and confirm exactly
  one automatic submission.
- **Receipt scan:** authenticate before camera/gallery opens, then confirm navigation returns
  directly to Receipt Scan.
- **Save:** authenticate from Review Expense, return to Review Expense, and confirm a second
  explicit save tap is required.
- Cancel each auth flow and confirm the pending action is cleared while the local draft is
  preserved.
- Kill the process after an action enters `EXECUTING`; reopening must show a user-initiated
  retry state rather than automatically duplicating the request.

### 10.4 Profile and privacy

1. Update display name, username, currency, and locale.
2. Upload JPEG, PNG, and WebP avatars below 5 MB.
3. Confirm unsupported MIME types and files above 5 MB are rejected.
4. Cause a profile-version conflict from two clients and confirm the stale update is rejected.
5. Link Google and email-link providers explicitly.
6. Confirm the final usable provider cannot be unlinked.
7. Sign out and verify cached server data is locked while drafts remain.
8. Sign in as a second internal account and verify the first account's server cache is cleared
   before profile UI is displayed.

### 10.5 Deletion and recovery

1. Reauthenticate within the five-minute recent-auth window.
2. Enter the exact confirmation text `DELETE`.
3. Submit deletion twice with the same idempotency operation and confirm one request.
4. Confirm immediate sign-out/cache lock and a 14-day recovery deadline.
5. Reauthenticate and cancel deletion.
6. Confirm the account returns to `ACTIVE`.
7. In a disposable test environment, advance an eligible deletion through scheduled erasure
   and confirm the outbox event is produced.

### 10.6 Guest-link compatibility

1. Create a new authenticated v2 expense and open its passcode-gated guest link.
2. Verify PostgreSQL stores only the guest passcode hash and salt, not the plaintext passcode.
3. Open an existing v1/D1 guest link and confirm fallback still works.

## 11. Configure staging and production

Repeat sections 3 through 10 with isolated resources.

### Staging

```text
Package: com.dps.evenup.staging
Firebase file: app/src/staging/google-services.json
Gradle properties:
  EVENUP_STAGING_AUTH_WEB_CLIENT_ID
  EVENUP_STAGING_AUTH_LINK_DOMAIN
App Check: Play Integrity
```

### Production

```text
Package: com.dps.evenup
Firebase file: app/src/prod/google-services.json
Gradle properties:
  EVENUP_PROD_AUTH_WEB_CLIENT_ID
  EVENUP_PROD_AUTH_LINK_DOMAIN
App Check: Play Integrity
```

For both environments:

1. Register debug, upload, Play App Signing, and CI certificate fingerprints as applicable.
2. Use a separate Web OAuth client ID.
3. Use a separate Firebase Hosting auth domain.
4. Use separate PostgreSQL, Hyperdrive, R2, and D1 resources.
5. Publish the exact legal URLs and record immutable Terms/Privacy version identifiers.
6. Update the flavor constants in `app/build.gradle.kts`.
7. Validate App Check metrics before setting `APP_CHECK_ENFORCED=true`.
8. Confirm production has no debug App Check token/provider.
9. Confirm all Worker origins and auth links use HTTPS.

Run release gates:

```shell
./gradlew assembleProdRelease
cd backend
npm test
npm run typecheck
```

Before public rollout, also run:

```shell
./gradlew connectedDevDebugAndroidTest
```

Then complete a manual accessibility pass:

- TalkBack labels and focus order;
- loading and error announcements;
- dynamic text scaling;
- email masking and resend cooldown;
- save confirmation;
- signed-out locked account state;
- deletion and reauthentication copy.

## 12. Production rollout order

Use this order to avoid locking out older clients:

1. Apply PostgreSQL migrations.
2. Provision Hyperdrive and R2.
3. Deploy the Worker with v2 routes, App Check observation, and
   `ALLOW_ANONYMOUS_V1_WRITES=true`.
4. Verify PostgreSQL-first/D1-fallback guest reads.
5. Distribute the authenticated Android build.
6. Observe Firebase Auth, Worker error rates, PostgreSQL connections, outbox backlog, and App
   Check metrics.
7. Enable Worker App Check enforcement.
8. After the minimum supported client has migrated to v2 writes, set
   `ALLOW_ANONYMOUS_V1_WRITES=false`.
9. Enable and monitor the privileged final-erasure outbox consumer.

Maintain a rollback path that preserves D1 guest reads and PostgreSQL account data. Do not
roll back by deleting migrations or account rows.

## 13. Troubleshooting

### Google sign-in returns a configuration or developer error

- Confirm the web OAuth client ID is used.
- Confirm the package name and SHA-1/SHA-256 match the installed variant.
- Download a fresh `google-services.json` after changing Firebase fingerprints.
- Confirm the Android and Web OAuth clients belong to the same Firebase project.
- Confirm the emulator has current Google Play services.

### Email link opens the browser instead of EvenUp

- Confirm the link host equals the flavor's `AUTH_LINK_DOMAIN`.
- Confirm the path starts with `/__/auth/links`.
- Inspect `adb shell pm get-app-links <PACKAGE>`.
- Confirm the release/debug SHA-256 is registered.
- Check `/.well-known/assetlinks.json` and wait for association propagation.
- Remember that only one installed package can own a domain at a time; dev/staging/prod should
  use separate auth domains.

### Worker returns `AUTH_NOT_CONFIGURED`

Set `FIREBASE_PROJECT_ID` to the Firebase project ID, not its numeric project number.

### Worker returns `INVALID_TOKEN`

- Confirm Android and Worker use the same Firebase project.
- Confirm the token is current and the device clock is correct.
- Confirm the request uses `Authorization: Bearer <Firebase ID token>`.
- Do not use a Google ID token directly against the Worker; Firebase must exchange it first.

### Worker returns `APP_CHECK_REQUIRED` or `INVALID_APP_CHECK_TOKEN`

- Register the emulator/CI debug token.
- Confirm audience is `projects/<PROJECT_NUMBER>`.
- Confirm issuer is `https://firebaseappcheck.googleapis.com/<PROJECT_NUMBER>`.
- Confirm the Android app is registered in App Check.
- Temporarily disable enforcement only in development while correcting setup.

### Worker returns `DATABASE_NOT_CONFIGURED`

- Confirm the binding is named `HYPERDRIVE`.
- Confirm its ID belongs to the active Wrangler environment.
- For local execution, export
  `CLOUDFLARE_HYPERDRIVE_LOCAL_CONNECTION_STRING_HYPERDRIVE`.
- Confirm the database permits TLS connections from Hyperdrive.

### Avatar upload intent fails

- Confirm `PROFILE_AVATARS` is bound.
- Confirm `PUBLIC_BASE_URL` is the externally reachable Worker origin.
- Confirm the file is JPEG, PNG, or WebP and no larger than 5 MB.
- Confirm Worker and R2 bucket belong to the same environment.

## 14. Official references

- [Firebase Google sign-in with Credential Manager](https://firebase.google.com/docs/auth/android/google-signin)
- [Firebase email-link authentication for Android](https://firebase.google.com/docs/auth/android/email-link-auth)
- [Firebase App Check debug provider](https://firebase.google.com/docs/app-check/android/debug-provider)
- [Firebase App Check with Play Integrity](https://firebase.google.com/docs/app-check/android/play-integrity-provider)
- [Verify App Check tokens on a custom backend](https://firebase.google.com/docs/app-check/custom-resource-backend)
- [Android App Link verification](https://developer.android.com/training/app-links/verify-applinks)
- [Cloudflare Hyperdrive setup](https://developers.cloudflare.com/hyperdrive/get-started/)
- [Cloudflare R2 Worker bindings](https://developers.cloudflare.com/r2/get-started/workers-api/)
