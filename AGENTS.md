# AGENTS.md

## Project

Setry is an Android-only shared expense MVP.

The app lets a user describe an expense by English text or local speech transcription, scan a receipt, or enter it manually; review and edit the structured data; allocate the expense; save it; and create a passcode-gated read-only share link.

## Current MVP goal

Build a fully functional pitch-ready MVP with scalable architecture.

Primary demo flow:

1. Open app.
2. Describe by text/voice, scan a receipt, or enter manually.
3. Clarify and review structured expense details.
4. Add participants.
5. Choose payer.
6. Assign items.
7. Allocate fees.
8. Review settlement.
9. Save expense.
10. Review/share guest link and four-letter passcode.
11. Open passcode-gated guest link.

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
Domain modules own business rules, validation, split calculation, fee allocation, rounding, and settlement logic.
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

## Money rules

Never use Float or Double for money.
Use integer minor units, for example cents.
Use deterministic rounding.
Distribute remainder cents by stable participant order.

Stable participant order:

1. Payer first if included.
2. Then participant creation order.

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
- Notifications (for example, a note asking a friend to confirm a recorded payment)
- Contacts import for finding friends
- PRO screen and gating (billing is a separate decision)
- Activity chips and filter sheet

The AI text/voice input and the passcode-gated guest share link stay, as described in the plan.
Work only on the phase that has been approved.

## Product scope rules

Do not implement out-of-scope features:

- In-app payments (moving money)
- Payment reminders
- Editing finalized expenses after save
- Email-code sign-in until its separate task is approved

Expense participants may be linked only to the authenticated user or an active mutual friend.
Manual guests and saved local reusable names remain supported and must never be auto-linked by
matching text.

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

## Implementation behavior

Prefer small, reviewable changes.
Do not refactor unrelated files.
Do not collapse modules to speed up implementation.
Do not add production dependencies without explicit approval.
Do not replace the architecture with a single-module or package-only structure.
When a task is complex, create a plan first and wait for approval.
Do not proceed to the next task unless explicitly asked.
