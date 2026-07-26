# Practical MVP Authentication Real-Device QA

**Verification date:** 26 July 2026

**Branch:** `codex/feature/authentication-profile`

**Build:** `devDebug`

**Device:** Samsung SM-A175F, Android 16 / API 36

**Scoped verdict:** **Reliable**

## Scope

This report supersedes the account/profile audit from 25 July 2026. The active MVP no longer
bootstraps an internal account. Google authentication protects only the operations that incur
OpenAI cost:

- AI expense interpretation and clarification.
- Receipt image parsing.

Manual entry, expense save/share, guest reads, and passcode access remain anonymous and
D1-backed. Profiles, usernames, email links, avatar storage, account deletion, Hyperdrive, and
PostgreSQL ownership are deferred to `PRODUCTION_ARCHITECTURE.md`.

## Root cause

The earlier `403` happened before Hyperdrive access. The physical Google session reported:

```text
provider category: GOOGLE
FirebaseUser.isEmailVerified: false
```

The previous bootstrap boundary unnecessarily required `email_verified`. The MVP does not use
email for identity, authorization, profile import, or account merging, so that claim is no
longer an authorization requirement. The Worker now validates the Firebase JWT signature,
algorithm, key ID, issuer, audience, subject, issued-at time, and expiry, then accepts only a
Google provider and uses the verified `sub` as the narrow cost-boundary principal.

The independent App Check failure was also confirmed: the current installation initially
returned typed `MissingRegistration`. Its current debug token was registered in Firebase,
after which Android acquired an App Check assertion successfully.

No token, Firebase UID, email, display name, receipt image, or request body is included in this
report.

## Environment safety checks

| Check | Result |
| --- | --- |
| Neon `account_expenses` row count before detaching Hyperdrive | `0` |
| Hyperdrive/R2 removed from active Worker bindings | Pass |
| Neon, Hyperdrive, and private R2 resources left provisioned | Pass |
| Worker App Check observation smoke test | Pass |
| Registered Samsung App Check assertion | Pass |
| Worker App Check enforcement enabled after successful device smoke test | Pass |
| Anonymous legacy AI/receipt endpoints closed after v2 verification | Pass |

## Real-device results

| Scenario | Actual result | Status |
| --- | --- | --- |
| Cold start while signed out | Opened New Expense directly | Pass |
| Google chooser launch | Opened only after explicit button press | Pass |
| Google chooser cancellation | Returned to authentication UI without false failure | Pass |
| Google sign-in | Firebase session created; no email rendered or persisted by feature UI | Pass |
| Auth status | Displayed **Signed in with Google** and **Sign out** only | Pass |
| AI v2 request before App Check enforcement | ID token present, HTTP `200` | Pass |
| App Check before registration | Typed `MissingRegistration`; visible in safe dev diagnostics | Pass |
| App Check after registration | Assertion present and reported `AVAILABLE` | Pass |
| AI v2 request after enforcement | ID token and App Check present, HTTP `200` | Pass |
| AI clarification | Continued through the same authenticated v2 route | Pass |
| Process restart | Draft and extracted clarification state restored | Pass |
| AI result | Reached Review once; no duplicate paid request observed | Pass |
| Receipt continuation | Opened Receipt Scan directly for signed-in user | Pass |
| Camera denied | Offered gallery fallback without capturing surroundings | Pass |
| Synthetic receipt parse | v2 returned `200`; two items and expected total rendered | Pass |
| Sign out | Firebase UI state became signed out; Credential Manager clear invoked by implementation | Pass |
| Draft after sign out | Description and extracted review state remained available | Pass |
| Signed-out manual expense | Item entry, two participants, payer, equal split, and settlement review completed without an auth prompt | Pass |
| Signed-out save/share | Anonymous D1 save completed and rendered a share link, QR code, and four-letter guest code | Pass |
| Crash/ANR inspection | No crash or ANR observed | Pass |
| Bearer/App Check leakage in app diagnostics | None observed | Pass |

The synthetic receipt contained no real purchase or personal data and was removed from the
device immediately after the test. The manual-flow expense also used synthetic names and
amounts.

## Deployed route policy

| Request | Expected/actual |
| --- | --- |
| `GET /health` | `200` |
| `POST /v2/ai/jobs` without App Check | `403 APP_CHECK_REQUIRED` |
| `POST /v1/expenses/interpret` anonymously | `401 AUTHENTICATED_V2_REQUIRED` |
| `POST /v1/receipts/parse` anonymously | `401 AUTHENTICATED_V2_REQUIRED` |
| `POST /v1/expenses` with invalid anonymous payload | `400 INVALID_EXPENSE_PAYLOAD`, proving no auth gate |
| Registered Samsung `POST /v2/ai/jobs` | `200` |
| Registered Samsung `POST /v2/receipts/parse` | `200` |

## Automated gates

| Gate | Result |
| --- | --- |
| `./gradlew assembleDevDebug` | Pass |
| Targeted auth/network/domain/data tests | Pass |
| `./gradlew connectedDevDebugAndroidTest` on SM-A175F | 7/7 pass |
| `./gradlew assembleProdRelease` without a production Firebase file | Pass; authentication compiled unconfigured |
| `backend/npm test` | 49 legacy and 19 v2 tests pass |
| `backend/npm run typecheck` | Pass, including Worker dry-run |

## Strengths retained

- Firebase and Credential Manager types remain isolated behind provider-neutral core contracts.
- Google chooser invocation is explicit; auto-select is disabled.
- Sign-out clears Firebase and Credential Manager state.
- The network boundary retries exactly one forced Firebase ID-token refresh after `401` and
  never retries `403`.
- App Check acquisition has typed failure reasons instead of silent header omission.
- Pending actions are persisted atomically and process-death recovery requires explicit retry.
- Local drafts are independent of authentication state.
- Worker and Android diagnostics contain request/route/status/code and boolean claim/token
  checks only.

## Remaining non-blocking observations

- Cold start on this debug build skipped roughly 46–47 frames. This is a general startup
  performance issue, not an authentication failure; profile it separately before release.
- Firebase Auth's own debug logging can print a Firebase UID in debuggable builds. EvenUp code
  does not log it, and release verification should confirm library debug logging is absent.
- The placeholder expense example visually resembles entered text. The action remains disabled
  until the user types, but a lighter placeholder treatment would reduce confusion.
- Navigating back from participant selection was observed once to rebuild Manual Entry with an
  empty item list. The forward signed-out save/share flow passes, so this is not an
  authentication-boundary failure, but draft/navigation ownership needs a regression test and
  a separate fix before the manual-entry flow is considered loss-proof.
- The active account Compose instrumentation coverage is intentionally small; expand it with
  large-text, focus-order, and activity-recreation cases as the UI stabilizes.

## Final assessment

The practical MVP authentication boundary is reliable for its stated scope: Google sign-in,
Firebase JWT verification, App Check enforcement, authenticated AI/receipt requests, one-time
continuation, sign-out, and draft preservation. It must not be represented as a full account
system. Any feature requiring server-owned profiles, history, deletion, or cross-device
ownership must first reintroduce the deferred internal-account architecture.
