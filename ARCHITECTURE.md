# Split Pay Architecture

## Required architecture

Use multi-module Clean Architecture with API/implementation separation.

The app module is the composition root.
Feature modules own UI.
Domain modules own business logic.
Data modules own integration and persistence.
Core modules provide reusable infrastructure.

## MVP module structure

```text
:app

:core:common
:core:model
:core:designsystem:api
:core:designsystem:impl
:core:navigation:api
:core:navigation:impl
:core:network:api
:core:network:impl
:core:datastore:api
:core:datastore:impl
:core:camera:api
:core:camera:impl
:core:speech:api
:core:speech:impl
:core:auth:api
:core:auth:impl
:core:database:api
:core:database:impl

:domain:receipt:api
:domain:receipt:impl
:domain:expense:api
:domain:expense:impl
:domain:participant:api
:domain:participant:impl
:domain:sharing:api
:domain:sharing:impl
:domain:expense-input:api
:domain:expense-input:impl
:domain:account:api
:domain:account:impl

:data:receipt:api
:data:receipt:impl
:data:expense:api
:data:expense:impl
:data:participant:api
:data:participant:impl
:data:sharing:api
:data:sharing:impl
:data:expense-input:api
:data:expense-input:impl
:data:account:api
:data:account:impl

:feature:expense-flow:api
:feature:expense-flow:impl
:feature:account:api
:feature:account:impl
```

## Dependency rules

### App

`:app` may depend on:

- feature impl modules
- domain impl modules
- data impl modules
- core impl modules

`:app` wires dependencies together.

### Feature implementation modules

Feature impl modules may depend on:

- own feature api
- domain api modules
- data api repository contracts
- core api modules
- design system api
- navigation api

Feature impl modules must not depend on data impl modules.

### Domain modules

Domain api modules contain:

- entities
- value objects
- use case interfaces
- domain errors/results

Domain impl modules contain:

- use case implementations
- validation
- calculation
- allocation
- settlement logic
- guest passcode generation and validation rules when they are Android-side business rules

Domain modules must not depend on Android UI, Compose, DTOs, or database entities.

### Data modules

Data api modules contain repository contracts.
Data impl modules contain:

- DTOs
- API services
- local persistence implementations
- mappers
- repository implementations

Data impl modules must hide DTOs and persistence entities from domain and feature layers.

## Recommended dependency graph

```text
:feature:expense-flow:impl
  -> :feature:expense-flow:api
  -> :domain:receipt:api
  -> :domain:expense:api
  -> :domain:participant:api
  -> :domain:sharing:api
  -> :core:designsystem:api
  -> :core:navigation:api
  -> :core:camera:api
  -> :core:speech:api
  -> :core:network:api
  -> :data:expense-input:api
  -> :domain:expense-input:api

:data:expense-input:impl
  -> :data:expense-input:api
  -> :domain:expense-input:api
  -> :core:network:api
  -> :core:datastore:api

:data:receipt:impl
  -> :data:receipt:api
  -> :domain:receipt:api
  -> :core:network:api

:data:expense:impl
  -> :data:expense:api
  -> :domain:expense:api
  -> :domain:receipt:api
  -> :domain:participant:api
  -> :core:network:api
  -> :core:datastore:api

:domain:expense:impl
  -> :domain:expense:api
  -> :domain:receipt:api
  -> :domain:participant:api
  -> :data:expense:api if repository contracts are needed
```

## Presentation pattern

Use one-way data flow:

```text
Screen -> UiEvent -> ViewModel -> UseCase -> Repository -> DataSource
ViewModel -> UiState -> Screen
```

Each screen should define:

- UiState
- UiEvent
- ViewModel
- Screen composable
- Route composable if navigation needs dependency collection

Navigation 3 must install saveable-state and ViewModel-store entry decorators. AI composer and editor ViewModels are created through explicit factories using dependencies supplied by the Hilt-injected navigation installer, so their lifetime follows the navigation entry without adding a Hilt Compose dependency.

The application shell has two top-level destinations with independent Navigation 3 back stacks:
`Friends` and `Activity`. Friends is the start and exit destination. `Add` is a centered button,
never a selected tab, and creates a fresh transient expense-flow stack over the selected tab. The
bottom bar is hidden for the whole expense flow. Closing restores the exact underlying screen;
Back pops expense steps, invokes guarded Close at its root, moves Activity root to Friends, and
exits from Friends root. Each persistent and transient stack owns separately decorated entries so
saveable state and ViewModels survive tab changes.
Invitation App Links construct a synthetic Friends stack so that Back always has a useful in-app
destination. Profile is opened from either root and pops back to the originating stack.

AI input state is persisted in DataStore through `AiExpenseSessionRepository`. The Worker interpretation call is stateless: every clarification sends prior extraction and history, while Android domain logic owns readiness, question ordering, defaults, participant matching, total-only allocation, and final validation.

## Domain use cases

Required P0 use cases:

```text
ParseReceiptUseCase
ValidateReceiptUseCase
CreateExpenseDraftUseCase
UpdateReceiptUseCase
AddParticipantUseCase
DeleteSavedParticipantUseCase
SelectPayerUseCase
AssignItemUnitsUseCase
AssignSharedItemUseCase
AssignCustomItemSplitUseCase
AssignPercentageItemSplitUseCase
ValidateItemAssignmentsUseCase
AllocateFeesUseCase
CalculateExpenseSummaryUseCase
ValidateExpenseBeforeSaveUseCase
SaveFinalizedExpenseUseCase
CreateShareLinkUseCase
GenerateGuestPasscodeUseCase
ValidateGuestPasscodeUseCase
PrepareAiExpenseUseCase
```

AI input repository contracts:

```text
AiExpenseInterpreter
AiExpenseSessionRepository
AiExpensePreferencesRepository
SpeechTranscriber
NetworkStatus
```

## MVP authentication boundary

Google authentication is required only for AI interpretation and receipt parsing:

```text
Android Google credential -> Firebase session -> Firebase ID token
-> authenticated Worker client -> /v2/ai/jobs or /v2/receipts/parse
```

`:core:auth:impl` owns Firebase and Credential Manager types. Public auth contracts remain
provider-neutral. `:domain:account` owns protected-action authorization, and
`:data:account` persists the small pending-action state machine in an auth-only DataStore.

The app starts at New Expense. Manual entry, `POST /v1/expenses`, sharing, and guest reads do
not require an account. The expense repository uses the ordinary Worker client; only AI and
receipt repositories receive the authenticated v2 adapter.

`:feature:account` owns contextual Google sign-in plus optional Friends-ready profile setup.
AI and receipt routes continue to authorize the verified Firebase subject without requiring
profile activation. Friends and future social routes use `RequireRegisteredAccountUseCase`,
which resolves Firebase `sub` to a PostgreSQL-owned internal Split Pay UUID.

Before activation, display name, email, and HTTPS photo URL remain ephemeral Firebase session
presentation. Activation sends only a user-confirmed display name, normalized username,
legal versions, and photo-consent boolean. Email is never stored or sent. When consented, the
Worker obtains the verified Google photo claim itself and copies it once into private R2.

Room caches server profile and social metadata, with mandatory internal-account ownership. It is
excluded from backup, locked on sign-out/unresolved identity, and clears the previous owner's
server cache before another account is exposed. Draft and saved-participant persistence remain
separate. The accepted Friends release adds the social modules and minimum authenticated expense
ownership described by `PRD_FRIENDS.md`; email links, editable uploads, provider linking, and
history UI remain deferred to `PRODUCTION_ARCHITECTURE.md`.

A friend-to-expense handoff stores only the selected internal user ID in an in-memory composition
service. Choose People resolves that ID again from the current owner's social repository before it
creates a linked participant. Sign-out and account switching convert every linked participant in
the open draft to its immutable guest snapshot before the previous social cache is locked and
cleared, preserving item and fee allocations.

Guest passcode rules:

- Android generates a four-letter passcode before saving a finalized expense.
- Passcode generation and local format validation belong in `:domain:sharing`.
- The save/share feature keeps the generated passcode in UI state so it can be shown and included in share-sheet text.
- Data repositories may send the passcode to the Worker, but DTOs must not leak into domain models.
- The Worker stores only salted passcode hashes and owns guest access verification, failure rate limiting, and remembered access cookies.

## Guest web rendering

The backend-rendered guest page derives display rows from the immutable saved payload:

```text
payload.receipt.items + payload.itemAssignments -> person item rows
payload.receipt.fees + payload.feeAllocations -> person fee rows
payload.baseAllocation -> total-only overall split rows
payload.receipt.descriptiveItems -> unpriced descriptive context
payload.summary.participantSummaries -> totals, paid amounts, net balances
payload.summary.settlementRows -> who owes whom
```

The guest page should be person-first. A participant row expands to show the exact items or total-only base share, unpriced descriptive context, split modes, fee allocations, discount credits, paid amount, total share, and settlement result for that participant.

## Post-pitch feature split

Redesign v2 added `:feature:home` and `:feature:groups`; the Add expense screens stay in
`:feature:expense-flow:impl` (Amount, Split, Scan, Items found, Type the items, Describe it,
Saved). Phase 3 adds `:domain:balance` and `:data:balance` (api/impl) for balances, payments and
currency conversion, and push notifications behind a `:core` api/impl pair. An earlier idea was
to split the expense flow into:

```text
:feature:new-expense
:feature:receipt-scan
:feature:receipt-review
:feature:people
:feature:assignment
:feature:fees
:feature:review-expense
:feature:share-expense
```

---

## Design reference integration

The design reference files live in:

```text
docs/design/figma/
```

Architecture rule:

- Design reference files are documentation only.
- Feature modules must not import or depend on files from `docs/`.
- Figma reference code must not be copied into production Android code.
- Implement native Compose screens using `:core:designsystem` components.

For UI implementation, use this dependency direction:

```text
:feature:expense-flow:impl -> :core:designsystem:api
:feature:expense-flow:impl -> :core:navigation:api
:feature:expense-flow:impl -> domain api modules
```

Do not introduce feature-to-design-file runtime dependencies.

## Account resolution and shell state

`AccountSessionState` is the source of truth for whether Friends can open. Its failure state owns
a stable domain reason (`AppAttestation`, `Network`, `ServiceUnavailable`, `InvalidResponse`, or
`Unknown`); UI code must not infer sign-out from an HTTP or infrastructure failure. Only an absent
Firebase identity or a verified `401` resolves to `SignedOut`.

`:data:account:impl` owns a single-flight `/v2/account` resolution. A forced resolution refreshes
both Firebase ID and App Check credentials. `:feature:account` awaits that result after Google
authentication, while `:feature:friends` maps it to its sealed access presentation.

The app composition root owns `AppShellViewModel`. It observes the active account plus owner-scoped
cached request/Activity counts and coordinates a single foreground account/social/Activity
refresh. `MainActivity` contains no direct repository queries. `:feature:expense-flow:impl` owns
the close coordinator and meaningful-draft discard policy.

## Activity projection and cache

`:domain:activity`, `:data:activity`, and `:feature:activity` use API/implementation boundaries.
PostgreSQL activity is a retryable projection of committed v2 expense and social mutations, not a
dependency of their transactions. Opaque keyset cursors and a monotonic account watermark provide
stable pagination and exact unread counts. Android Room stores the owner-scoped feed, pagination,
seen state, and last successful sync. Authenticated expense reads map immutable server snapshots to
`SavedExpense`; UI renders those values without invoking calculation rules.
