# Setry MVP Tasks

## Working rules

- Execute one task at a time.
- Do not continue to the next task unless explicitly asked.
- Prefer small, reviewable changes.
- Run the most specific relevant validation command before claiming a task is done.
- Calculation-related changes require domain unit tests.
- Guest-view work must follow `API_CONTRACT.md`, `DESIGN_SYSTEM.md`, and `docs/design/STITCH_REFERENCE.md`.
- Friends work is post-MVP and follows `PRD_FRIENDS.md` plus `TASK_FRIENDS_IMPLEMENTATION.md`.

## Foundation

### T000 - Restore instruction and planning files

Goal: Keep repo planning docs present and internally consistent.

Done when:

- `AGENTS.md`, `MVP_SCOPE.md`, `ARCHITECTURE.md`, `CALCULATIONS.md`, `API_CONTRACT.md`, `DESIGN_SYSTEM.md`, `TASKS.md`, and `docs/design/STITCH_REFERENCE.md` agree on MVP behavior.

### T001 - Verify Android project baseline

Goal: Confirm the Android project builds with the expected Gradle structure.

Validation:

```bash
./gradlew assembleDebug
```

### T002 - Verify module boundaries

Goal: Confirm API/implementation module boundaries match `ARCHITECTURE.md`.

Done when:

- Feature modules do not depend on data implementation modules.
- Domain modules remain free of Android UI, Compose, DTO, and persistence dependencies.

## Domain and Calculation

### T010 - Implement money, quantity, and percentage value objects

Goal: Keep money in integer minor units and percentages in basis points.

Validation:

```bash
./gradlew :domain:receipt:api:test :domain:expense:api:test
```

### T011 - Implement item assignment validation

Goal: Validate full, unit, shared equal, custom amount, and percentage item assignments.

Validation:

```bash
./gradlew :domain:expense:impl:test
```

### T012 - Implement fee allocation

Goal: Allocate fees equally, proportionally, or by custom amount with deterministic rounding.

Validation:

```bash
./gradlew :domain:expense:impl:test
```

### T013 - Implement final settlement calculation

Goal: Produce participant summaries and settlement rows from receipt, participants, payer, assignments, and fee allocations.

Validation:

```bash
./gradlew :domain:expense:impl:test
```

### T014 - Implement guest passcode domain rules

Goal: Generate and validate four-letter guest passcodes in `:domain:sharing`.

Requirements:

- Generate exactly four letters.
- Normalize user-visible values by trimming and uppercasing.
- Do not put backend hashing or storage rules in domain.

Validation:

```bash
./gradlew :domain:sharing:impl:test
```

### T015 - Implement AI expense preparation and total-only calculations

Goal: Turn a structured AI extraction into a valid draft using client-owned clarification ordering and deterministic domain rules.

Requirements:

- Enforce at least two participants and a payer in the participant set.
- Support itemized assignments plus total-only equal base allocation.
- Allocate signed fees and discounts deterministically.
- Default/flag date and currency; derive or default/flag title.
- Require confirmation for possible saved-participant matches.

Validation:

```bash
./gradlew :domain:expense-input:impl:test :domain:expense:impl:test
```

## Backend

### T050 - Implement Worker health endpoint

Goal: `GET /health` returns `{ "ok": true }`.

Validation:

```bash
cd backend
npm test
```

### T051 - Implement D1 expense storage

Goal: Create or migrate the D1 schema for immutable finalized expenses.

Requirements:

- Store finalized payload JSON.
- Store generated share ID separately.
- Add nullable guest passcode hash and salt columns for new protected shares.
- Preserve legacy rows without passcode metadata.

Validation:

```bash
cd backend
npm test
```

### T052 - Implement receipt parse endpoint

Goal: `POST /v1/receipts/parse` calls OpenAI from the Worker and returns structured receipt data.

Validation:

```bash
cd backend
npm test
```

### T053 - Implement finalized expense save endpoint

Goal: `POST /v1/expenses` stores immutable expense payloads and returns share link metadata.

Requirements:

- Validate finalized payload shape.
- Validate `guestAccess.passcode` for new clients.
- Store only a salted passcode hash.
- Do not return plaintext passcode from the Worker.

Validation:

```bash
cd backend
npm test
```

### T054 - Implement finalized expense fetch endpoint

Goal: `GET /v1/expenses/:shareId` returns saved payloads by share ID.

Requirements:

- Protected rows require a remembered guest-access cookie or `X-Setry-Guest-Passcode`.
- Legacy rows without passcode metadata remain public.

Validation:

```bash
cd backend
npm test
```

### T055 - Implement AI expense interpretation endpoint

Goal: `POST /v1/expenses/interpret` returns a full merged structured extraction from English text.

Requirements:

- Use strict OpenAI Structured Outputs from the Worker only.
- Keep the endpoint stateless and preserve stable references across clarification turns.
- Enforce 4,000/1,000 character limits and 10 clarification turns.
- Handle refusals, incomplete responses, rate limits, timeout, and unavailable upstream safely.
- Perform semantic validation with at most one repair attempt.
- Log metadata only; never log descriptions, answers, transcripts, prompts, or model output.

Validation:

```bash
cd backend && npm test && npm run typecheck
```

### T056 - Protect cost-bearing AI and receipt endpoints

Goal: Require Google-backed Firebase authentication only for AI interpretation and receipt
parsing while keeping manual save/share anonymous.

### T057 - Add the Friends-ready account foundation

Goal: Add optional profile activation without changing the existing cost boundary.

Done when:

- Google-only sessions can use AI/receipt before account activation.
- PostgreSQL owns the internal UUID, display name, unique username, legal acceptance, and
  14-day deletion lifecycle.
- Consented Google photos are copied once into private R2 and can be removed.
- Room profile rows are account-owned, excluded from backup, and cannot bleed across users.
- Manual expense save/share remains anonymous and D1-backed.

Validation:

```shell
./gradlew :domain:account:impl:test :data:account:impl:test :core:database:impl:test
cd backend && npm test && npm run typecheck
```

Requirements:

- Expose `/v2/ai/jobs` and `/v2/receipts/parse`.
- Verify standard Firebase JWT claims without requiring email claims.
- Do not access Hyperdrive or R2.
- Keep `POST /v1/expenses` available.
- Close legacy anonymous AI/receipt routes only after real-device verification.
- Observe App Check before staged enforcement.

Validation:

```bash
cd backend && npm test && npm run typecheck
./gradlew :core:network:impl:testDebugUnitTest :domain:account:impl:test
```

### T057 - Polish contextual Google sign-in and identity-only Account

Goal: Make Google authentication clear and trustworthy without introducing a server profile.

Requirements:

- Use typed AI-description, AI-clarification, and receipt-scan sign-in reasons.
- Render Google display name, optional email, and HTTPS photo from the live Firebase session
  only.
- Do not persist, log, analyze, or send Google identity presentation fields to the Worker.
- Disable Coil memory and disk caching for the transient Google photo.
- Keep manual creation and sharing visibly available while signed out.
- Require confirmation before sign-out and clear Firebase, Credential Manager, and pending
  auth state without touching drafts or saved participant names.
- Preserve atomic, exactly-once pending-action continuation across process recreation.

Validation:

```bash
./gradlew :core:auth:impl:testDebugUnitTest \
  :domain:account:impl:test \
  :data:account:impl:testDebugUnitTest \
  :feature:account:impl:connectedDebugAndroidTest
./gradlew assembleDevDebug assembleProdRelease
```

### T061 - Implement base guest web page

Goal: `GET /e/:shareId` renders a mobile-first, read-only page using the guest Stitch reference.

Requirements:

- No payment UI.
- White/black premium style.
- Show expense title, merchant/date/total, payer, settlement summary, and participant overview.

Validation:

```bash
cd backend
npm test
```

### T062 - Implement guest web error states

Goal: Render safe missing-link, invalid-passcode, and locked-out states.

Requirements:

- Do not expose stack traces.
- Do not reveal backend internals.
- Keep the page visually consistent with the guest view.

Validation:

```bash
cd backend
npm test
```

### T063 - Add guest passcode save contract

Goal: Wire the save contract for Android-generated four-letter passcodes.

Requirements:

- Accept `guestAccess.passcode` in `POST /v1/expenses`.
- Hash and salt the passcode before storage.
- Keep no plaintext passcode in `payload_json`.
- Existing no-passcode rows remain readable as legacy public shares.

Validation:

```bash
cd backend
npm test
```

### T064 - Add guest passcode verification, remembered access, and rate limiting

Goal: Gate protected guest pages with `POST /e/:shareId/access`.

Requirements:

- Render a passcode form before showing protected expense details.
- Set a secure remembered-access cookie after successful verification.
- Rate-limit repeated failures, recommended threshold 5 failed attempts per 10 minutes.
- Track attempts by share ID and privacy-preserving client key.

Validation:

```bash
cd backend
npm test
```

### T065 - Add person-level guest breakdown

Goal: Make the guest page explain exactly what each participant pays for.

Requirements:

- Person list is the primary interaction.
- Expanding a participant shows item shares, split method labels, fee allocations, discounts, paid amount, total share, net balance, and settlement result.
- Use saved `itemAssignments`, `feeAllocations`, and `summary`; do not invent missing rows.
- Full names only.

Validation:

```bash
cd backend
npm test
```

## Android Data and Share Flow

### T067 - Send guest passcode during save

Goal: Generate a four-letter passcode before saving and include it in the save request.

Requirements:

- Keep generation in domain/sharing.
- Keep the generated passcode in saved/share UI state.
- Do not depend on backend echoing plaintext passcode.

Validation:

```bash
./gradlew :data:expense:impl:test :feature:expense-flow:impl:test
```

### T068 - Update Saved / Share screen for passcode

Goal: Show the link and generated passcode clearly after save.

Requirements:

- Link and passcode are visually separate.
- Share-sheet text includes both values.
- Keep the screen simple and read-only.

Validation:

```bash
./gradlew :feature:expense-flow:impl:compileDebugKotlin
```

### T069 - Implement AI session, preferences, connectivity, and speech data

Goal: Persist the local AI session and defaults, call the interpretation endpoint, observe connectivity, and transcribe locally through Android `SpeechRecognizer`.

Requirements:

- Never upload, retain, or log audio.
- Restore interrupted processing as a retryable state without auto-submission.
- Cancel active HTTP work and reject stale request IDs.
- Clear raw local session data only after save or explicit discard.

Validation:

```bash
./gradlew :core:network:impl:testDebugUnitTest :data:expense-input:impl:testDebugUnitTest
```

## Android Screens

### T070 - Implement New Expense screen

Use:

- `docs/design/stitch/new_expense/screen.png`
- `docs/design/stitch/new_expense/code.html`

The primary action is the multiline AI composer. Keep scan and manual actions below it, remove example chips/privacy card, and implement text/voice, clarification, offline, retry, cancellation, defaults, and discard/regeneration confirmation states.

### T074 - Implement AI extracted-details editor and direct Review return

Goal: Edit multiple extracted fields together and update the shared draft/session repository before returning directly to Review.

Validation:

```bash
./gradlew :feature:expense-flow:impl:testDebugUnitTest
```

### T071 - Implement Receipt Scan screen

Use:

- `docs/design/stitch/receipt_scan/code.html`
- `DESIGN_SYSTEM.md`

### T072 - Implement Manual Receipt Entry screen

Use:

- `docs/design/stitch/manual_entry/screen.png`
- `docs/design/stitch/manual_entry/code.html`

### T073 - Implement Receipt Review screen

Use:

- `docs/design/stitch/receipt_review/screen.png`
- `docs/design/stitch/receipt_review/code.html`

### T080 - Implement Choose People screen

Use:

- `docs/design/stitch/choose_people/screen.png`
- `docs/design/stitch/choose_people/code.html`

### T081 - Implement saved participant names

Goal: Store reusable local participant names with DataStore.

### T090 - Implement Assign Items screen skeleton

Use:

- `docs/design/stitch/assign_items/screen.png`
- `docs/design/stitch/assign_items/code.html`

### T091 - Implement full item assignment UI

Goal: Support tap-person-then-tap-items assignment.

### T092 - Implement quantity assignment UI

Goal: Support quantity/unit-based item assignment.

### T093 - Implement Item Split bottom sheet

Use:

- `docs/design/stitch/item_split/screen.png`
- `docs/design/stitch/item_split/code.html`

### T094 - Implement shared/custom/percentage split UI

Goal: Support all MVP split modes with inline validation.

### T100 - Implement Fees Allocation screen

Use:

- `docs/design/stitch/fees_allocation/screen.png`
- `docs/design/stitch/fees_allocation/code.html`

### T101 - Implement Review Expense screen

Use:

- `docs/design/stitch/review_expense/screen.png`
- `docs/design/stitch/review_expense/code.html`

Expand it for AI drafts with original description, pricing mode, editable facts/items, people, assignments/base split, fees/discounts, review flags, and direct editor-return navigation.

### T102 - Implement calculation details UI

Goal: Show expandable calculation details before save.

### T103 - Implement Saved and Share screen

Use:

- `docs/design/stitch/expense_saved/screen.png`
- `docs/design/stitch/expense_saved/code.html`

Also include the generated four-letter guest passcode.

### T104 - Implement Android share sheet

Goal: Share a message containing both the guest link and passcode as separate values.

### T110 - Add CameraX capture

Goal: Capture receipt images from camera.

### T111 - Add Android Photo Picker gallery import

Goal: Import receipt images from gallery.

### T120 - Demo hardening and error states

Use:

- `docs/design/stitch/validation_states/screen.png`
- `docs/design/stitch/validation_states/code.html`

Goal: Polish empty states, validation, network errors, save failures, and loading states for the primary demo flow.

### T130 - Deliver accepted Activity and transient Add flow

Follow `PRD_ACTIVITY.md` and `TASK_ACTIVITY_IMPLEMENTATION.md`: implement the Friends/Add/Activity
shell, stale-while-revalidate loading, durable Activity projection, account-scoped offline cache,
read-only authenticated expense detail, and server-side Google-avatar synchronization.
