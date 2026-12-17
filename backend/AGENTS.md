# Backend AGENTS.md

## Scope

These instructions apply to the Cloudflare Worker backend.

## Required context for backend work

Before backend implementation, read:

- root `AGENTS.md`
- `API_CONTRACT.md`
- `MVP_SCOPE.md`
- `PRD_FRIENDS.md` and `TASK_FRIENDS_IMPLEMENTATION.md` for social work
- `PRD_ACTIVITY.md` and `TASK_ACTIVITY_IMPLEMENTATION.md` for Activity and avatar-sync work
- `PRODUCTION_ARCHITECTURE.md` for PostgreSQL-backed v2 work
- `DESIGN_SYSTEM.md` and the Figma `ui v2` guest screens only when rendering the guest web page

## Backend responsibilities

The Worker must:

- hide the OpenAI API key
- parse receipt images through OpenAI
- interpret English expense descriptions through stateless OpenAI Structured Outputs
- save finalized immutable expenses in D1
- return finalized expenses by public share ID
- verify guest passcodes for protected share links
- render a simple passcode-gated read-only guest page
- own the authenticated account, Friends, invitation, block, and linked-participant policy boundary
- store account/social/authenticated-expense data in PostgreSQL through Hyperdrive
- project the bounded Activity feed asynchronously and authorize immutable expense-detail reads
- validate and copy verified Google profile images to private R2 without persisting provider URLs
- compute balances between friends from signed-in expenses and recorded payments, per currency
- record, undo, confirm, and mark payments "Not received", with idempotency and activity notes
  for both people (no money moves through Split Pay)
- fetch daily exchange rates on the cron and convert balance totals for display only
- match opted-in users with hashed contact details sent by the app, without storing them
- send push notifications (payment notes and reminders) through Firebase Cloud Messaging from
  background work, never inline in a user request
- own groups: membership, group expenses and group balances (per pair, not simplified)

## Security rules

Never expose the OpenAI API key to Android.
Do not log receipt image payloads.
Do not log AI descriptions, clarification answers, transcripts, prompts, or model output.
Do not store receipt images unless explicitly requested.
Guest links must be unguessable and passcode-gated for new shares.
Legacy rows without passcode metadata remain public.
Do not store plaintext guest passcodes; store salted hashes only.
Rate-limit repeated guest passcode failures.
Remember successful guest access with a secure cookie.
Use random base62 share IDs, preferably 8-12 characters.
Return safe error messages to clients.
Friends routes must apply block policy in both directions, use transactions for multi-row
mutations, store invitation tokens only as hashes, and never treat possession of a UUID as
authorization.
Payments: only the two people involved may record, undo, confirm, or reject a payment; both
must still be friends and not blocked; amounts are positive integer minor units in a supported
currency; never more than one undo or rejection per payment.
Groups: only active members may read a group, its expenses and balances; a member adds only
their own active friends who have not blocked them; a member may leave only when their balance in
the group is zero in every currency; a group with no members left is marked deleted, and its
expenses stay immutable.
Exchange rates: store rates as fixed-point integers with their source and date; never change a
stored expense or payment amount when rates change.
Contacts matching: accept only SHA-256 hashes of normalized emails (computed on the device),
apply the keyed hash (`CONTACT_DISCOVERY_KEY`) on the server, compare against users who opted in
to being findable, rate-limit requests, and never store or log the submitted hashes.
Push: store device tokens per account; the app deletes its token on sign-out and the server
drops tokens FCM reports as unregistered and all of an account's tokens on account deletion; and never
put expense content beyond names and amounts in a notification. Reminders: at most one per
friend pair per 24 hours, only when the recipient owes the sender.

## Guest web design rules

For `GET /e/:shareId`, use the guest view reference:

- Figma `ui v2`: guest view web screen

The guest page must be mobile-first, read-only, uses the Figma design tokens (`docs/design/figma/tokens.md`), and is visually consistent with the Android app. It does not need to use the Android design system, but it should preserve the same product hierarchy and tone.

For protected shares, first render a simple four-letter passcode gate. After access is verified, render a person-first breakdown where expanding a participant shows their items or total-only base split, unpriced descriptive items, split methods, fee allocations, discounts, paid amount, total share, and settlement result.

## D1 MVP schema

```sql
CREATE TABLE expenses (
  id TEXT PRIMARY KEY,
  share_id TEXT NOT NULL UNIQUE,
  title TEXT NOT NULL,
  payload_json TEXT NOT NULL,
  guest_passcode_hash TEXT,
  guest_passcode_salt TEXT,
  created_at TEXT NOT NULL
);

CREATE INDEX idx_expenses_share_id ON expenses(share_id);
```

Use nullable passcode columns so existing no-passcode rows remain public.
Use a separate rate-limit table or equivalent Worker storage for failed guest passcode attempts.

## Required routes

```http
GET /health
POST /v1/receipts/parse
POST /v1/expenses/interpret
POST /v1/expenses
GET /v1/expenses/:shareId
POST /e/:shareId/access
GET /e/:shareId
```

The accepted post-MVP Friends route inventory is defined by `PRD_FRIENDS.md`. Those protected
v2 routes supplement rather than replace the anonymous MVP routes above.

## Validation commands

Use the repository's Worker commands when available. Prefer:

```bash
npm test
npm run typecheck
npm run dev
```

If commands do not exist yet, add minimal scripts and document them.

## Local Worker commands

Run Worker commands from `backend/`:

```bash
npm install
npm test
npm run typecheck
npm run db:migrate:local
npm run dev
```

Local health check:

```bash
curl http://localhost:8787/health
```

Secrets and bindings for later milestones:

- Configure `OPENAI_API_KEY` as a Worker secret when implementing receipt parsing in T054.
- Configure `OPEN_EXCHANGE_RATES_APP_ID` as a Worker secret for the daily exchange-rate refresh
  (Redesign v2 Phase 3). Without it the cron skips the refresh and converted totals are unavailable.
- `EXPENSES_DB` is the D1 binding for saved finalized expenses.
- Replace the local placeholder `database_id` in `wrangler.toml` with the Cloudflare D1 database ID before production deploy.
