# Practical MVP Authentication Real-Device QA

**Verification date:** 29 July 2026

**Branch:** `codex/feature/authentication-profile`

**Build:** `devDebug`

**Device:** Samsung SM-A175F, Android 16 / API 36

**Scoped verdict:** **Reliable for Google cost authorization; Friends-ready account extension
awaits deployed-environment verification**

## Scope

This report records the verified Google authentication pass from 29 July 2026 and the later
Friends-ready account extension. Google authentication protects the operations that incur
OpenAI cost independently of account activation:

- AI expense interpretation and clarification.
- Receipt image parsing.

Manual entry, expense save/share, guest reads, and passcode access remain anonymous and
D1-backed. A Google user can now explicitly activate the minimum durable profile Friends will
need: internal UUID, display name, username, legal acceptance, and an optional consented private
Google-photo copy. Email links, contacts, Friends graph, expense ownership, and subscriptions
remain deferred.

The account extension has automated local coverage but is not marked as passing on the Samsung
or deployed Worker until migration, secrets, and live account smoke tests are completed. The
historical results below remain evidence for the unchanged Google/AI/receipt boundary only.

## Root cause

The earlier `403` happened before Hyperdrive access. The physical Google session reported:

```text
provider category: GOOGLE
FirebaseUser.isEmailVerified: false
```

The previous bootstrap boundary unnecessarily required `email_verified`. The MVP may present
email from the live Android session, but does not use it for authorization, ownership, profile
import, or account merging, so that claim is not an authorization requirement. The Worker now
validates the Firebase JWT signature, algorithm, key ID, issuer, audience, subject, issued-at
time, and expiry, then accepts only a Google provider and uses the verified `sub` as the narrow
cost-boundary principal.

The independent App Check failure was also confirmed: the current installation initially
returned typed `MissingRegistration`. Its current debug token was registered in Firebase,
after which Android acquired an App Check assertion successfully.

No token, Firebase UID, email, display name, receipt image, or request body is included in this
report.

## Environment safety checks

| Check | Result |
| --- | --- |
| Neon `account_expenses` row count before detaching Hyperdrive | `0` |
| Hyperdrive/R2 isolated to account routes | Implemented locally; live smoke pending |
| Existing Neon, Hyperdrive, and private R2 reused | Configuration restored; live verification pending |
| Hyperdrive target/runtime role | Verified: `evenup_dev` / `evenup_dev_worker` |
| Private R2 | Verified in EEUR; zero objects; no account upload performed |
| PostgreSQL migrator URL available | Blocked: not present in the local environment |
| Firebase administrative Worker secrets | Blocked: only `OPENAI_API_KEY` is currently configured |
| Worker App Check observation smoke test | Pass |
| Registered Samsung App Check assertion | Pass |
| Worker App Check enforcement enabled after successful device smoke test | Pass |
| Anonymous legacy AI/receipt endpoints closed after v2 verification | Pass |

## Real-device results

| Scenario | Actual result | Status |
| --- | --- | --- |
| Cold start while signed out | Opened New Expense directly | Pass |
| Account while signed out | Explained anonymous manual creation/sharing and showed the branded Google button | Pass |
| Google sign-in from Account | Firebase session created and Account updated in place | Pass |
| Account identity | Live Google name, optional email, and photo semantics rendered; no values copied into QA evidence | Pass |
| Account photo fallback | Deterministic initial remains beneath absent/failed photo requests; Coil caches disabled | Pass |
| Account feature rows | AI and receipt **Enabled**; shared links **Available without sign-in** | Pass |
| Sign-out confirmation cancellation | Dialog dismissed and session remained signed in | Pass |
| Sign-out confirmation | Firebase UI state became signed out and Account remained open | Pass |
| Google chooser launch | Opened only after explicit branded-button press | Pass |
| Google chooser cancellation | Returned to Account/contextual UI without false failure | Pass |
| AI-description context | Displayed **Sign in to organize this expense** with exact trust copy | Pass |
| AI-clarification context | Displayed **Sign in to continue organizing** and draft-preservation copy | Pass |
| Receipt context | Displayed **Sign in to scan receipts** | Pass |
| AI v2 request before App Check enforcement | ID token present, HTTP `200` | Pass |
| App Check before registration | Typed `MissingRegistration`; visible in safe dev diagnostics | Pass |
| App Check after registration | Assertion present and reported `AVAILABLE` | Pass |
| AI v2 request after enforcement | ID token and App Check present, HTTP `200` | Pass |
| AI continuation after clean-install sign-in | One `/v2/ai/jobs` request returned `200` and opened one clarification state | Pass |
| AI clarification | Preserved answer/session state and used its distinct authentication reason | Pass |
| Process restart | Draft and extracted clarification state restored | Pass |
| AI result | Reached Review once; no duplicate paid request observed | Pass |
| Receipt continuation | Opened Receipt Scan directly after authentication | Pass |
| Camera denied | Offered gallery fallback without capturing surroundings | Pass |
| Synthetic receipt parse | App Check and ID token present; v2 returned `200`; two items and expected total rendered | Pass |
| Sign out cleanup | Firebase and Credential Manager cleared; pending auth state cleared by the use case | Pass |
| Draft after sign out | Description and extracted review state remained available | Pass |
| Signed-out manual expense | Item entry, two participants, payer, equal split, and settlement review completed without an auth prompt | Pass |
| Signed-out save/share | Anonymous D1 save completed and rendered a share link, QR code, and four-letter guest code | Pass |
| Crash/ANR inspection | No crash or ANR observed | Pass |
| Bearer/App Check leakage in app diagnostics | None observed | Pass |

The synthetic receipt contained no real purchase or personal data and was removed from the
device immediately after the test. The manual-flow expense also used synthetic names and
amounts. Temporary accessibility hierarchies used for boolean/bounds assertions were deleted
from both host and device; no identity screenshots were retained.

During the clean-install pass, the App Check debug token rotated and initially produced typed
`MissingRegistration` plus `403 APP_CHECK_REQUIRED`. The current token was registered under
the development Android app, then the local clipboard and temporary bridge were cleared.
Both protected routes subsequently returned `200`. This was environment drift, not an
authentication UI defect.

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
| Account feature Compose instrumentation | 7/7 pass on SM-A175F |
| `./gradlew connectedDevDebugAndroidTest` on SM-A175F | 7/7 pass |
| `./gradlew assembleProdRelease` without a production Firebase file | Pass; authentication compiled unconfigured |
| `backend/npm test` | 49 legacy and 19 v2 tests pass |
| `backend/npm run typecheck` | Pass, including Worker dry-run |

The table above is the 29 July Google-auth baseline. The Friends-ready change must append fresh
results for the account/domain/data tests, migration test against empty and `0001` schemas,
Compose instrumentation, release build, Worker deployment smoke, and sanitized device logs.

### Friends-ready local and disabled-first rollout — 2 August 2026

| Gate | Result |
| --- | --- |
| `./gradlew assembleDevDebug` | Pass |
| Core auth/network/database and account domain/data tests | Pass |
| Account feature instrumentation on SM-A175F | 7/7 pass |
| `./gradlew connectedDevDebugAndroidTest` on SM-A175F | 7/7 pass |
| `./gradlew assembleProdRelease` | Pass |
| `backend/npm test` | 49 legacy + 28 v2 pass; PostgreSQL integration test skipped safely |
| `backend/npm run typecheck` and Worker dry-run | Pass |
| Scoped running-process Logcat identity/token patterns | 0 |
| Scoped running-process crashes/ANRs | 0 |
| Disabled-first Worker deployment | Pass; version `c8c1b02e-e6a2-4421-a28f-acc2b71ef29a` |
| Deployed `/health` | `200` |
| Deployed unauthenticated `/v2/account` after propagation | `403 APP_CHECK_REQUIRED`, not `404` |
| Deployed anonymous legacy AI | `401 AUTHENTICATED_V2_REQUIRED` |
| Deployed invalid anonymous manual save | `400`, proving no authentication gate |

The deployed account feature remains disabled. No PostgreSQL account query, profile activation,
avatar write, deletion, or Firebase administrative operation was attempted.

## Strengths retained

- Firebase and Credential Manager types remain isolated behind provider-neutral core contracts.
- Google identity mapping prefers the provider record, validates HTTPS photos, and keeps
  presentation fields in the live session only.
- The Account photo disables Coil memory and disk caching and retains a deterministic initial.
- Signed-out Account clearly distinguishes protected AI/receipt capabilities from anonymous
  manual creation and shared links.
- Google chooser invocation is explicit; auto-select is disabled.
- Sign-out clears Firebase and Credential Manager state.
- The network boundary retries exactly one forced Firebase ID-token refresh after `401` and
  never retries `403`.
- App Check acquisition has typed failure reasons instead of silent header omission.
- Pending actions are persisted atomically and process-death recovery requires explicit retry.
- Local drafts are independent of authentication state.
- Worker and Android diagnostics contain request/route/status/code and boolean claim/token
  checks only.
- New Account/auth copy is localized, screen content scrolls at large text, and identity text
  wraps instead of clipping.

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
- Rotation and process-recreation behavior are covered by the existing app suite and pending
  action unit tests. A future dedicated TalkBack exploratory pass should still validate
  spoken focus order with a human listener before store release.

## Friends-ready verification still required

- Apply `0001` then forward-only `0002` to the existing Neon database and repeat `0002`.
- Verify the `evenup_dev_worker` grants, Hyperdrive connection, and private EU R2 bucket.
- Install the Firebase administrative secrets used by revocation/deletion checks.
- Deploy with account setup disabled first, then enable development after smoke tests.
- Verify activation, stable UUID, private avatar copy/removal, username reservation, conflict
  handling, second-account cache isolation, deletion request, and cancellation on the Samsung.
- Confirm AI/receipt still succeed with account infrastructure unavailable and manual D1
  save/share still works signed out.

Do not change these items to Pass without new evidence from the named environment.

## Final assessment

The polished practical MVP authentication boundary remains reliable for its verified scope: contextual
Google sign-in, identity-only Account presentation, Firebase JWT verification, App Check
enforcement, authenticated AI/receipt requests, one-time continuation, confirmed sign-out, and
draft preservation. The local implementation now includes the minimum durable account foundation
needed by Friends, but that extension remains conditionally releasable until the live checks above
pass. It is not a Friends graph and must not be represented as one.
