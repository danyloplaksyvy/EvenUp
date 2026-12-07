# Practical MVP Authentication Real-Device QA

**Verification date:** 3 August 2026

**Branch:** `codex/feature/setry-friends`

**Build:** `devDebug`

**Device:** Samsung SM-A175F, Android 16 / API 36

**Scoped verdict:** **Friends implementation, automated gates, App Check, and the enabled account
boundary pass; active-profile and multi-account device validation remain conditional on the
environment gates below**

## Scope

This report records the verified Google authentication pass from 29 July 2026 and the Friends
vertical slice completed on 2 August 2026. Google authentication protects the operations that incur
OpenAI cost independently of account activation:

- AI expense interpretation and clarification.
- Receipt image parsing.

Manual entry, signed-out expense save/share, guest reads, and passcode access remain anonymous and
D1-backed. An active Setry account can use the PostgreSQL-backed Friends graph and authenticated v2
expense save with linked participants. Email links, contacts, groups, history, subscriptions, and
notifications remain deferred.

The historical results below remain evidence for the unchanged Google/AI/receipt boundary. The
new Friends tables distinguish repository/automated evidence from live enabled-device evidence;
the latter is not marked passing without the exact environment check.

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
| Hyperdrive/R2 isolated to account routes | Pass; enabled account lookup reached PostgreSQL only after Firebase and App Check verification |
| Setry Neon, Hyperdrive, D1, and private R2 provisioned | Pass for development binding metadata and account lookup; no avatar write performed |
| Hyperdrive target/runtime role | Verified: `setry_dev` / `setry_dev_worker` |
| Private R2 | Verified in EEUR; zero objects; no account upload performed |
| Disposable PostgreSQL integration target | Pass; schema-only Neon branch used for the test run and deleted immediately afterward |
| Firebase administrative Worker secrets | Pass; required service-account secret names are present and values were not read |
| Worker App Check observation smoke test | Pass |
| Registered Samsung App Check assertion | Pass; current installation reports `AVAILABLE` |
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
Both protected routes subsequently returned `200`. The registration drift was environmental,
but presenting **Continue with Google** for that state was an authentication UI defect: Firebase
identity was still valid. The Friends recovery change now presents an authenticated App Check
setup/error state and retries credential/account resolution without reopening Google.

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
| `backend/npm test` | 49 legacy and 52 v2 tests pass; no PostgreSQL tests skipped |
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
| `backend/npm test` | 49 legacy + 52 v2 pass; all 17 PostgreSQL integration tests ran against a disposable schema-only Neon branch |
| `backend/npm run typecheck` and Worker dry-run | Pass |
| Scoped running-process Logcat identity/token patterns | 0 |
| Scoped running-process crashes/ANRs | 0 |
| Disabled-first Worker deployment | Pass; version `c8c1b02e-e6a2-4421-a28f-acc2b71ef29a` |
| Deployed `/health` | `200` |
| Deployed unauthenticated `/v2/account` after propagation | `403 APP_CHECK_REQUIRED`, not `404` |
| Deployed anonymous legacy AI | `401 AUTHENTICATED_V2_REQUIRED` |
| Deployed invalid anonymous manual save | `400`, proving no authentication gate |
| Temporary `workers.dev` `/health` after Setry resource provisioning | `200` |
| Temporary `workers.dev` unauthenticated `/v2/account` | `403 APP_CHECK_REQUIRED` |
| Authenticated Samsung `/v2/account` with App Check | Reached Worker feature gate and returned `503 ACCOUNT_FOUNDATION_DISABLED` |
| Android dev build with temporary Worker URL override | Installed and launched successfully on SM-A175F |
| Current deployed Worker bindings and development flags | Pass; Setry D1, Hyperdrive, EU R2, and all three Friends flags verified on version `fdaa2cc7-239f-4ae7-a54b-bd717f88dcbc` |
| Full `testDevDebugUnitTest`, `assembleDevDebug`, and `assembleProdRelease` after Friends hardening | Pass |
| `lintDevDebug` | Pass |
| Friends feature Compose instrumentation on SM-A175F | 10/10 pass |
| App instrumentation on SM-A175F | 7/7 pass |
| Invitation invalid/accepted terminal token cleanup | Pass in ViewModel regression tests |
| Account resolution during concurrent Google sign-in state change | Race reproduced, fixed, and covered by regression test |
| Enabled Samsung `/v2/account` after current App Check registration | Pass; `200` with the expected activation-required account state |
| Account database-client lifecycle regression | Live `500` reproduced, fixed by awaiting route work before client shutdown, deployed, and reverified as `200` |
| Development Worker after lifecycle fix | Pass; version `7665b410-2241-4465-93e8-2eae925b7d40` |

### Disposable PostgreSQL integration — 3 August 2026

| Gate | Result |
| --- | --- |
| Disposable target isolation | Pass; a schema-only Neon branch was created for this run |
| Empty-schema and previous-schema migrations | Pass, including a second idempotency application |
| Social constraint and authorization tests | Pass |
| Duplicate, reciprocal, accept/block, and invitation-consumption races | Pass |
| Authenticated expense persistence, eligibility, immutable snapshots, and D1 fallback | Pass |
| Test-created schemas | Dropped by the suite |
| Disposable Neon branch and local connection material | Deleted after the successful run |

The disabled-first deployed account feature was verified before locally enabling the development
rollout flags. No PostgreSQL account query, profile activation, avatar write, deletion, or Firebase
administrative operation was attempted during this gate.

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
- Firebase Auth's own debug logging can print a Firebase UID in debuggable builds. Setry code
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

## Environment validation still required

- Activate a designated development Setry profile using an explicitly chosen public display name
  and username, with explicit acceptance of Setry's Terms and Privacy Policy. The current signed-in
  identity correctly reaches the activation-required state; no profile values were chosen or
  submitted during this pass.
- Use two active Setry accounts to exercise send, accept, decline, cancel, remove, block, unblock,
  linked-expense save, friend-usage ordering, and cross-account cache isolation on real devices.
- Provision `setry.app`, Digital Asset Links, and the Play listing before validating the App Link,
  web fallback, and install-referrer invitation handoff. Until then the temporary Worker URL is
  suitable for APIs, but it cannot prove the planned `https://setry.app/i/{token}` handoff.
- Complete a human TalkBack/focus-order pass and the end-to-end passcode-gated linked-expense share.

Do not change these items to Pass without new evidence from the named environment.

## Friends recovery QA sequence — 12 August 2026

Run the final pass in this order so the recorded App Check state belongs to the tested APK:

1. Full connected suite on SM-A175F and `Pixel_10`.
2. Final APK install on both targets.
3. Protected request and per-install debug-token registration in Firebase.
4. Retry Friends without Google; verify App Check `AVAILABLE`, `/v2/account` `200`, and
   `/v2/friends` `200`.
5. Verify the Workers.dev association, installed-app invite open, and generic browser fallback.
6. Use one account per target for search, incoming/outgoing direct actions, badge, invitation,
   replay, remove, block, and unblock.
7. Save a linked v2 expense, verify passcode-gated guest read, and test removal-race guest
   conversion without allocation loss.
8. Switch accounts sequentially on the Samsung and verify profile, request, friend, and badge
   isolation.
9. Regression-smoke signed-out manual, text, voice, receipt, v1 save, and v1 guest sharing.
10. Complete a human TalkBack/focus pass and normal, 1.3x, and 2x font-scale visual review.

Record only request IDs, stable error codes, status codes, and boolean token availability. Do not
retain usernames, display names, account IDs, invite tokens, expense data, or identity screenshots.

## Final assessment

The repository now contains the complete Friends vertical slice and authenticated v2 expense
foundation, and its available automated, build, lint, route, Compose, App Check, and enabled account
boundary gates pass. Development remains conditionally releasable—not production-ready—until an
explicitly configured active test profile and the remaining environment checks above pass. Staging
and production flags remain off, and no `setry.app` handoff is claimed before that domain and its
asset links exist.
