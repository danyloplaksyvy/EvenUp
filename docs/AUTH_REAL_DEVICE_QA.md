# Authentication and Profile Real-Device QA

**Audit date:** 25 July 2026  
**Branch:** `codex/feature/authentication-profile`  
**Build:** `devDebug`  
**Device:** Samsung SM-A175F, Android 16 / API 36  
**Verdict:** **Not reliable**

## Executive result

The local-first signed-out experience is usable and the underlying architecture has several
strong safety properties. Google Credential Manager also creates a Firebase session correctly,
and the registered Firebase App Check debug client now sends a valid attestation token to the
deployed Worker.

The authenticated vertical slice is not releasable. A valid Google-created Firebase session from
the physical device receives `403` from `POST /v2/account/bootstrap`. The app does not explain the
failure at the point where it occurs; after recreation it reduces the state to a generic **Try
again** screen. Because account bootstrap never completes, profile, provider linking, account
switching, avatar, protected-action continuation, and deletion-recovery E2E coverage are blocked.

Worker App Check enforcement remains deliberately disabled. Enabling it before authenticated
bootstrap succeeds would add another failure mode without improving the current security posture.

No account deletion was attempted. No Android production fixes were implemented during this
audit.

## Infrastructure prepared

| Component | Development configuration | Result |
|---|---|---|
| Firebase | Project `evenup-dev-1eb20` | Google sign-in works; physical App Check debug token registered |
| Neon | Project `evenup-dev`, AWS Frankfurt, database `evenup_dev` | Ready |
| PostgreSQL roles | Default owner as migrator; `evenup_dev_worker` as runtime role | Least-privilege grants verified |
| PostgreSQL schema | `0001_accounts.sql` | Applied twice; all 9 tables present; idempotent |
| Hyperdrive | `evenup-dev-accounts` | Bound as `HYPERDRIVE` |
| R2 | Private EU bucket `evenup-dev-profile-avatars` | Bound as `PROFILE_AVATARS`; no public `r2.dev` domain |
| Worker | `https://evenup-worker.danyaplaksyvy.workers.dev` | Deployed with v2 routes |
| App Check enforcement | `APP_CHECK_ENFORCED=false` | Intentionally observation-only |

The nine PostgreSQL tables are `users`, `profiles`, `legal_acceptances`,
`username_reservations`, `account_deletion_requests`, `idempotency_records`, `outbox_events`,
`account_expenses`, and `avatar_upload_intents`.

Migration validation covered both an empty disposable database and a second application to an
already-migrated schema. The runtime role could use the intended objects without receiving
migration ownership.

### Infrastructure decision

Neon PostgreSQL behind Cloudflare Hyperdrive plus private R2 is a good fit for the architecture
that is already specified:

- PostgreSQL provides the transactions, uniqueness constraints, optimistic versions,
  idempotency records, and account lifecycle relationships required by the account domain.
- Hyperdrive keeps Worker-to-PostgreSQL connection management practical.
- R2 is appropriate for private avatar storage while the Worker controls object access and
  validation.

It is not the simplest possible MVP stack. D1 plus R2 would have fewer vendors and less setup,
and a managed platform such as Supabase could combine auth, PostgreSQL, and storage. Those
alternatives become more practical only if the architecture is deliberately simplified or
Firebase Auth is replaced. With the current Firebase/Worker/PostgreSQL contracts, changing now
would add migration work without addressing the observed reliability defects. Keep the current
development stack, but automate migrations, binding checks, and environment smoke tests before
adding more environments.

## Acceptance gates

| Gate | Result | Evidence |
|---|---|---|
| `./gradlew :app:assembleDevDebug` | Pass | APK assembled and installed on the Samsung |
| Account domain/data unit tests | Pass | Domain and data account test tasks completed |
| `backend/npm test` | Pass | 49 legacy Worker tests and 10 v2 tests passed |
| `backend/npm run typecheck` | Pass | TypeScript check and Wrangler dry-run passed |
| Empty-schema PostgreSQL migration | Pass | Disposable database migrated successfully |
| Idempotent PostgreSQL migration | Pass | `0001_accounts.sql` applied a second time |
| `./gradlew connectedDevDebugAndroidTest` | Pass | 7/7 existing instrumented tests passed on SM-A175F |
| `./gradlew assembleProdRelease` | Blocked | Missing environment-owned production `google-services.json` |
| Worker `/health` | Pass | HTTP `200` |
| Unauthenticated `/v2/account/bootstrap` | Pass | HTTP `401`, no longer `404` |
| Unauthenticated avatar upload intent | Pass | HTTP `401` |
| Authenticated bootstrap | Fail | HTTP `403` after Firebase sign-in and registered App Check |
| App Check protected-call observation | Partial | Header is present and verifies as a debug-provider token; bootstrap still fails |
| Authenticated R2 upload and retrieval | Blocked | Requires successful account bootstrap |

The production build failure is an expected environment gap, not permission to commit a
production Firebase file. Production Firebase configuration and release signing must continue to
be injected outside source control.

## Real-device scenarios

### Signed-out and contextual authentication

| Scenario | Expected | Actual | Result |
|---|---|---|---|
| Fresh launch | Explain local use and authentication boundary | Clear local-first message, **Continue without an account**, and **Sign in** | Pass |
| Open contextual auth | Providers appear without automatically launching Google | Google and email choices render; chooser is not automatic | Pass |
| Cancel auth | Return to origin without corrupting local state | Returned cleanly | Pass |
| Invalid email | Block or explain invalid input | Inline **Enter a valid email address.** appears only after submit | Partial |
| Email accepted | Mask address and start 60-second cooldown | Masking and countdown appeared | Pass |
| Email delivery | Sign-in email arrives | Targeted Gmail searches found no sign-in email during the audit window | Fail / investigate |
| Same-device email completion | Complete without re-entering known originating email | Not reached; implementation requires manual email entry | Blocked, static defect |

The signed-out screen is one of the strongest pieces of the flow. It tells users what can be done
locally and does not pretend that an account is required before it is actually needed.

### Google sign-in and bootstrap

| Step | Actual result |
|---|---|
| Press **Continue with Google** | Credential Manager chooser opened |
| Dismiss chooser | Returned to auth screen without a false error |
| Select primary account | Firebase Auth created a session |
| App Check before registration | Firebase reported failed app attestation; client continued without a useful user-facing explanation |
| App Check after registration | Worker request contained a valid Firebase App Check debug-provider assertion |
| Worker bootstrap | Returned `403` |
| Immediate UI | Remained on authentication UI with no actionable bootstrap explanation |
| Activity/process recreation | Root showed generic **Try again** and **Continue without an account** |

Cloudflare request evidence confirmed that the failed bootstrap carried:

```text
Authorization: present and platform-redacted
X-Firebase-AppCheck: present
X-Request-Id: present
response status: 403
```

The raw bearer and App Check values are intentionally not retained in this report.

`APP_CHECK_ENFORCED` was `false`, so App Check verification cannot produce this response. In the
current bootstrap path, the remaining explicit `403` is `VERIFIED_EMAIL_REQUIRED`. This makes an
`email_verified` claim mismatch the strongest explanation, but it is not proven until a
privacy-safe boolean-only claim inspection is added. Do not weaken the verified-email rule to
make the smoke test pass.

Both development identities are visible as active Google-provider users in Firebase. The first
identity created the failing physical-device session. A second-account Android bootstrap was not
attempted because the primary account could not establish an internal EvenUp UUID.

### App Check

The development choice is sound: use Firebase's debug provider on physical development devices
and CI, and reserve Play Integrity for staged/release builds. Play Integrity registration failure
does not block development testing.

Observed strengths:

- The debug provider is selected only for the development build.
- Registration immediately changed the device request from missing/placeholder attestation to a
  real App Check assertion.
- Worker enforcement is independently configurable.

Observed risks:

- Android converts App Check acquisition errors to `null`, then silently omits the header.
- The UI cannot distinguish an attestation problem from bootstrap, authentication, or network
  failure.
- A privileged Cloudflare JSON tail included the complete short-lived App Check assertion even
  though the Authorization header was redacted. The tail was stopped and its output was not
  persisted. Treat live-tail access as privileged and never attach raw tail output to tickets.

The registered debug secret was stored only in a mode-`600` temporary file and deleted after
registration. Temporary Neon admin/runtime connection files were also deleted.

### Network and lifecycle

| Scenario | Actual | Result |
|---|---|---|
| Offline before retry | **Try again** produced no offline-specific explanation | Fail |
| Restore connectivity | Wi-Fi and mobile data restored and verified enabled | Pass |
| Portrait/landscape | Core auth/root content remained visible in landscape | Pass |
| Large text at 1.5x | Content remained readable and scrollable | Pass |
| Restore accessibility settings | Font scale restored to `1.0`; portrait restored | Pass |
| Activity recreation after bootstrap failure | State recovered as generic retry screen | Partial |
| Crash/ANR inspection | None observed | Pass |
| Android log token scan | No Firebase ID token or Authorization bearer found | Pass |

### Protected actions, profile, providers, and account lifecycle

The following scenarios could not be exercised end to end because they require a resolved
internal account:

- AI automatic one-time resume.
- Receipt scan continuation.
- Save continuation with explicit final confirmation.
- Force-stop during `EXECUTING` and user-initiated retry.
- Profile field editing and optimistic version conflicts.
- Valid and invalid avatar uploads.
- Linking Google and email to the same internal UUID.
- Sign-out/sign-in with each provider.
- Second-account cache isolation.
- Deletion recovery cancellation.

Deletion was intentionally out of audit scope. Static and unit-test evidence is included below
where it is meaningful, but it does not replace E2E acceptance.

After the connected suite, Gradle removed the test target APK. The audited `devDebug` APK was
reinstalled. The device now shows the clean signed-out root screen. Both Firebase development
users remain active; neither was deleted or disabled.

## Severity-ranked findings

### P0 — Authenticated bootstrap rejects a valid development sign-in

**Reproducibility:** 100% in the tested primary Google flow.

**Expected:** Firebase sign-in plus registered App Check bootstraps an internal account and returns
`READY` or `USERNAME_REQUIRED`.

**Actual:** `POST /v2/account/bootstrap` returns `403`. No internal account UUID is available to the
Android app.

**Evidence:** Firebase session creation in device logs; Worker request contains Authorization,
App Check, and request ID; App Check enforcement is disabled; Worker returns `403`.

**Impact:** All authenticated/profile and protected-action features are unavailable.

**Recommendation:** Add privacy-safe authentication diagnostics that record only rejection code,
provider category, `hasEmail`, and `emailVerified` booleans. Confirm the physical Google Firebase
ID-token claim. Correct the Firebase/provider/token exchange or the claim interpretation while
retaining verified-email enforcement. Add a real signed development-token bootstrap smoke test
before deployment.

### P0 — Bootstrap failure is invisible at the moment of failure

**Reproducibility:** 100% after the failing Google selection.

The authentication screen remains visually unchanged. Only after recreation does a generic retry
state appear, with no cause, request ID, offline distinction, sign-out action, or provider retry.

**Recommendation:** Model bootstrap as a visible, dedicated state on the current auth route:
**Setting up your account**, then a specific recoverable failure card with **Retry setup**,
**Use the app locally**, and **Sign out**. Preserve a short support-safe request ID. Never render
cached protected content until internal account ownership is resolved.

### P0 — Sensitive-operation revocation is not Firebase-aware

`enforceRevocation` compares the Firebase token `iat` only with EvenUp's PostgreSQL
`token_valid_after`. It does not check Firebase refresh-token revocation or
`tokensValidAfterTime`, despite the production architecture requiring a revocation-aware path for
high-risk operations.

**Recommendation:** For deletion, provider changes, and other sensitive operations, add a
Firebase Admin/Identity Platform-backed revocation check on a trusted server path. Cache a
privacy-safe result only for a short interval. Keep the existing internal cutoff for EvenUp
deletion/sign-out invalidation.

### P1 — App Check failures are silently downgraded

Firebase App Check acquisition is wrapped in `runCatching(...).getOrNull()`. The network layer
then omits `X-Firebase-AppCheck` without attaching an attestation-specific failure to UI state.

**Recommendation:** Return a typed attestation result. In observation mode, record a
privacy-safe metric and show a diagnostic only in development. In enforced environments, fail
locally with a specific recoverable error before sending a request without the header.

### P1 — `RetryRequired` pending actions have no visible retry route

Persistence correctly changes an action left in `EXECUTING` by a dead process to
`RetryRequired`. No account or expense UI consumes that state to present a user-initiated retry.
Save continuation can therefore remain stale.

**Recommendation:** Add one shared pending-action recovery card at the safe origin. It must show
the protected action type, **Retry**, and **Cancel**. Retry atomically transitions
`RetryRequired → Executing`; cancellation clears only the pending action and preserves the draft.
Never automatically retry an action recovered from `EXECUTING`.

### P1 — `USERNAME_REQUIRED` has no real product path

The Worker currently creates a profile and username during bootstrap, so its
`USERNAME_REQUIRED` response is effectively unreachable. Android maps the status but treats it as
an active account and has no required-username destination.

**Recommendation:** Choose one contract and test it:

1. Keep server-generated usernames and remove `USERNAME_REQUIRED`; let users edit later, or
2. Return `USERNAME_REQUIRED` before profile completion and navigate to a blocking,
   accessible username screen with availability and offline recovery.

For a pitch-ready MVP, option 1 is more practical and reduces first-sign-in friction.

### P1 — Email completion loses originating-device context

The completion route requires the email to be entered again even when the link is opened on the
same device that requested it.

**Recommendation:** Store only the pending email and request timestamp in the no-backup
auth DataStore, prefill it for the matching same-device link, and clear it on completion,
cancellation, expiry, replacement, or sign-out. Cross-device links should continue to request the
email.

### P1 — No account/auth Compose instrumentation suite

The connected gate's seven tests cover existing app behavior, not the authentication/account
screens. There are no account feature Android tests for copy, focus, accessibility, loading,
email cooldown, deep-link duplication, or pending-action continuation.

**Recommendation:** Add an injected fake auth/account graph and deterministic clock. Cover all
account states, large text, TalkBack semantics, IME actions, cooldown, duplicate callbacks,
rotation, process recreation, and the three protected-action policies.

### P1 — Privileged Worker tail exposes App Check assertions

Cloudflare's JSON tail redacted Authorization but included the full short-lived App Check request
header. The application did not log it, and no assertion is retained in this report.

**Recommendation:** Limit tail access, avoid raw JSON request-event sharing, use structured
application logs that never include request headers, and document token redaction in the
incident/QA runbook. If tail output is ever exported outside the trusted team, revoke the
corresponding debug registration.

### P2 — Error, progress, localization, and input UX are incomplete

- Bootstrap and offline errors collapse to generic copy.
- The Google button has weak progress feedback after selection.
- Several strings are assembled or hardcoded in Kotlin, including sensitive-action reason text.
- The email button becomes enabled for any nonblank value and validates only after submission.
- Email autofill, IME action, keyboard dismissal, and focus progression are limited.
- Error categories from Worker responses are not mapped to actionable UI messages.

**Recommendation:** Move all user-facing strings to localized resources, validate email as the
user leaves the field, add email autofill and `ImeAction.Done`, keep the CTA disabled for
obviously invalid input, announce progress/errors through live regions, and map stable backend
error codes to recovery actions.

## Positive findings

- Firebase implementation details stay behind provider-neutral contracts in `core:auth`.
- Google Credential Manager starts only after an explicit user action.
- Sign-out clears both Firebase and Credential Manager credential state.
- The authenticated network client attaches Firebase bearer, App Check, and request-ID headers
  without application-level token logging.
- A `401` causes exactly one forced Firebase/App Check refresh retry.
- The same logical request ID is intentionally retained across that one retry, which supports
  correlation; add an attempt number if per-attempt telemetry is needed.
- The Android App Link is narrow and verified for `/__/auth/links`.
- Room profile rows and queries are account-owned.
- Sign-out/cache-lock architecture preserves local drafts separately from server account data.
- Pending actions are persisted atomically, expire, claim once, and detect process death during
  execution.
- Email sent-state masking and the 60-second resend cooldown are clear.
- Auth/root Compose layouts survived portrait, landscape, and 1.5x text without clipping in the
  tested states.
- The Worker rejects unauthenticated v2 account/avatar requests and validates JWT algorithm,
  issuer, audience, expiry, subject, key, and verified email in unit tests.
- Avatar upload code checks allowed MIME type, non-empty size, 5 MB limit, matching intent, and
  file signature before writing to R2.

## Recommended release sequence

1. Diagnose and fix the bootstrap `403` without weakening verified-email validation.
2. Add explicit bootstrap progress/failure UI and typed App Check errors.
3. Add a signed development-token Worker smoke test and enable App Check only after it returns
   `200`.
4. Make the username contract decision; server-generated username is recommended for the MVP.
5. Add pending-action retry UI and auth/account instrumentation tests.
6. Repeat Google, email-link, provider linking, two-account isolation, profile/avatar, offline,
   process-death, and protected-action tests on the Samsung.
7. Enable development Worker App Check enforcement and rerun the same flows.
8. Configure isolated staging Firebase/PostgreSQL/R2 and repeat before any production rollout.
9. Supply production Firebase configuration and signing through CI, then rerun
   `assembleProdRelease`.

The next release candidate should not be called conditionally reliable until authenticated
bootstrap, both providers, account switching, and all three protected continuations pass without
cache bleed, duplicate requests, or lost drafts.

## Sanitized evidence policy

Screenshots and UI hierarchies were captured for the signed-out root, authentication screen,
Google chooser, email-sent state, bootstrap retry, landscape, large text, and offline retry.
Committed evidence is summarized as visible text and expected/actual results rather than retaining
Google account chooser screenshots or notification content.

Log inspection retained only statuses and header presence. Firebase ID tokens, App Check
assertions, debug secrets, Neon URLs/passwords, full device serial, and raw personal email
evidence are excluded. Temporary secret files were securely removed after the audit.
