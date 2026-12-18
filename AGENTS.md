# AGENTS.md

## Project

Split Pay is an Android-only app for splitting shared expenses with friends.

The product was renamed from Setry to Split Pay in Phase 6.1. Only what users see says Split
Pay; the package and applicationId (`com.dps.setry`), modules, `Setry*` code names, Firebase
projects, Cloudflare resources and the `setry.app` domain keep the old name.

A user adds an expense by typing the amount, scanning a receipt, typing the items, or describing
it by English text or local speech transcription; chooses who paid and how to split it; saves
it; and shares a passcode-gated read-only link with anyone not on Split Pay. Signed-in users keep
balances with their Split Pay friends and settle up by recording payments made outside the app.

The pitch-ready MVP (`MVP_SCOPE.md`) is the baseline. Redesign v2 (`docs/REDESIGN_V2_PLAN.md`)
is the active delivery and follows the Figma `ux v2` flow.

## Main flow (Redesign v2)

1. Open the app on Home.
2. Tap **+** to open Amount: type the total, currency, name and date.
   Alternatives from Amount: Scan receipt (then Items found), Type the items, or Describe it
   (AI text or voice, with clarification).
3. Split: who paid, then Equally, Amount, Percent, or Items (per-item and per-fee options).
4. Save expense.
5. Saved: share the guest link and four-letter passcode with someone not on Split Pay.
6. A guest opens the passcode-gated link.
7. Signed-in friends see balances and can settle up (Phase 3).

## Active post-MVP Friends and Activity delivery

The accepted Friends release extends the MVP without changing the anonymous manual and guest
sharing paths. Friends implementation work must also read:

- `PRD_FRIENDS.md`
- `TASK_FRIENDS_IMPLEMENTATION.md`
- `PRD_ACTIVITY.md`
- `TASK_ACTIVITY_IMPLEMENTATION.md`
- `PRODUCTION_ARCHITECTURE.md`

For this delivery, Friends, requests, blocks, invitation links, linked expense participants,
Activity, read-only authenticated expense detail, Google avatar synchronization, and the minimum
authenticated v2 expense-save foundation are in scope. The MVP scope document
continues to describe the pitch-ready baseline; it is not a prohibition on this accepted
post-MVP release.

## Read these project references before implementation

Before making implementation decisions, read:

- `MVP_SCOPE.md`
- `ARCHITECTURE.md`
- `CALCULATIONS.md`
- `API_CONTRACT.md`
- `DESIGN_SYSTEM.md`
- `TASKS.md`

For UI work, the Figma file **SPLIT PAY** (`3PRXWpVbe3JStiSAfcODyc`) is the design source of
truth: the `design system`, `ui v2`, and `ux v2` pages. Token snapshots live in
`docs/design/figma/`. Figma reference code is never production code. Implement native Jetpack
Compose screens using project design system components.

## Architecture rules

Use multi-module Clean Architecture with API/implementation separation.

The app module is the composition root.

Feature modules own UI, ViewModels, UI state, and UI events.
Domain modules own business rules, validation, split calculation, fee allocation, rounding, settlement, balance, and currency conversion logic.
Data modules own network, local persistence, DTOs, repositories, and mappers.
Core modules provide shared infrastructure through stable APIs.

Forbidden dependencies:

- feature impl -> data impl
- domain -> Compose
- domain -> Android UI
- domain -> Retrofit/Ktor DTOs
- domain -> database entities
- data impl -> feature impl
- backend secrets -> Android app

Allowed dependency direction:

```text
:app -> feature impl, domain impl, data impl, core impl
feature:*:impl -> feature:*:api, domain:*:api, data:*:api, core:*:api
feature:*:impl -> core:designsystem:api, core:navigation:api
domain:*:impl -> domain:*:api and data:*:api only when use cases need repository contracts
data:*:impl -> data:*:api, domain:*:api, core:*:api
core:*:impl -> core:*:api
```

## Android stack

Use:

- Kotlin
- Jetpack Compose
- Material 3 customized through the design system
- Hilt
- Coroutines
- Flow
- Kotlin Serialization
- Retrofit or Ktor
- DataStore for MVP draft and saved participant persistence unless there is a strong reason for Room
- CameraX
- Android Photo Picker / Activity Result APIs

## Backend stack

Use:

- Cloudflare Worker
- Cloudflare D1
- PostgreSQL through Cloudflare Hyperdrive for accounts, Friends, and authenticated expenses
- OpenAI API only from the Worker, never from Android directly

Required backend endpoints:

```http
GET /health
POST /v1/receipts/parse
POST /v1/expenses
GET /v1/expenses/:shareId
POST /e/:shareId/access
GET /e/:shareId
```

These are the anonymous v1 routes. Signed-in features use the v2 routes listed in
`API_CONTRACT.md` and `PRODUCTION_ARCHITECTURE.md` (accounts, friends, activity, expenses, and
from Redesign v2 Phase 3 balances, payments, exchange rates, contacts matching and push).

## Money rules

Never use Float or Double for money.
Use integer minor units, for example cents.
Use deterministic rounding.
Distribute remainder cents by stable participant order.

Stable participant order:

1. Payer first if included.
2. Then participant creation order.

Expenses and payments are stored in their own currency. Currency conversion is for display
only: a friend's total is converted to the user's default currency at the latest daily rate,
using fixed-point integer rates and half-even rounding. A payment stores the rate it was
converted at, so recorded history never changes when rates move. See `CALCULATIONS.md`.

Use percentage basis points for percentage splits.

```text
10000 basis points = 100 percent
2500 basis points = 25 percent
```

## Active Redesign v2 delivery

The accepted Redesign v2 (`docs/REDESIGN_V2_PLAN.md`) follows the Figma `ux v2` / `ui v2` flow and
brings these into scope, phase by phase:

- Groups
- Balances across expenses and Settle up by recording a cash or bank payment (no money moves)
- Notifications: in-app notes in Activity and push notifications (for example, a note asking a
  friend to confirm a recorded payment)
- Payment reminders, sent only as push notifications (see the rules below)
- Finding friends from contacts by matching them with Split Pay accounts (opt-in, hashed; see the
  privacy rules below)
- Showing a friend's balance as one total converted to the user's default currency
- PRO screen and gating (billing is a separate decision)
- Activity chips and filter sheet
- Email + 6-digit code sign-in, with codes sent by the Worker through Resend (Phase 6.1)

The AI text/voice input and the passcode-gated guest share link stay, as described in the plan.
Work only on the phase that has been approved, and only on the approved step within it.

## Product scope rules

Do not implement out-of-scope features:

- In-app payments, payment links, or bank integration (no money moves through Split Pay)
- Reminders by email, SMS or any channel other than push notifications, and automatic or
  scheduled reminders
- Editing finalized expenses after save
- Email-link sign-in (email + 6-digit code sign-in is in scope from Phase 6.1)

Expense participants may be linked only to the authenticated user or an active mutual friend,
or, in a group expense, to another active member of that group (members need not be friends with
each other; they are added by a friend who is already a member).
Manual guests and saved local reusable names remain supported and must never be auto-linked by
matching text.

Balances, payments and reminders:

- Balances count only signed-in (v2) expenses where both the payer and the other person are
  Split Pay accounts. Guests and anonymous shares have no balance.
- A recorded payment counts as soon as it is saved. The other person can confirm it or mark it
  "Not received", which undoes it; the person who recorded it can undo it.
- Reminders are sent only when the friend owes the user, only by push notification, at most one
  per friend per 24 hours, and never automatically.

Contacts:

- Contacts matching is opt-in on both sides: users choose to be findable, and the app asks for
  the contacts permission with a clear explanation first.
- Contact emails are normalized (trimmed, lowercased) and hashed with SHA-256 on the device;
  only the hashes leave it. The server applies its own keyed hash (a Worker secret, never in the
  app) before comparing them with findable users, and stores none of them.

## UI rules

Figma (`design system`, `ui v2`, `ux v2` pages) is the design source of truth; `DESIGN_SYSTEM.md`
summarizes it and holds the behavior rules.
Use the project design system components.
Do not hardcode colors, sizes, or fonts inside feature screens; use design system tokens.
Follow the Figma visual direction: green brand, near-white canvas, Rubik and Lato, mascot cast.
Use bottom sheets for complex item split configuration.
Keep screens focused on one task.

Match Figma layout, hierarchy, spacing, tone, and screen states. Implement the UI in native Compose.

Saved/share UI must show the generated four-letter guest passcode near the share link and use share text that includes both values separately.
Guest web UI must be read-only, passcode-gated for new shares, and person-first: selecting or expanding a participant shows their item shares, fee shares, discount credits, paid amount, total share, and settlement result.

## Domain rules

Business logic must be in domain modules, not ViewModels.
Calculation-related changes require unit tests.
ViewModels orchestrate use cases and produce UI state.
Repositories hide network and local persistence details.
DTOs and database entities must not leak into domain or feature layers.

## Testing rules

Before claiming completion, run the most specific relevant validation command.
Domain logic must have unit tests.
Calculation engine tests are P0.

Minimum domain test coverage:

- Equal split with remainder cents
- Quantity-based item assignment
- Shared equal item split
- Custom amount item split
- Percentage item split
- Equal fee allocation
- Proportional fee allocation
- Custom fee allocation
- Final settlement calculation
- Invalid assignment blocks save
- Invalid fee allocation blocks save
- Balance between two friends across expenses and payments, per currency
- Currency conversion with half-even rounding
- Payment undo and "Not received" restore the previous balance

## Implementation behavior

Prefer small, reviewable changes.
Do not refactor unrelated files.
Do not collapse modules to speed up implementation.
Do not add production dependencies without explicit approval.
Do not replace the architecture with a single-module or package-only structure.
When a task is complex, create a plan first and wait for approval.
Do not proceed to the next task unless explicitly asked.
