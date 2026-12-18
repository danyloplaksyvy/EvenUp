# Split Pay API Contract

## Base URL

Use environment-specific Worker base URL.

Android should receive only the Worker URL. Android must never contain the OpenAI API key.

## Common response behavior

Use JSON responses for API endpoints.
Use safe error messages.
Do not expose OpenAI internal error details directly to the client.

Suggested error shape:

```json
{
  "error": {
    "code": "RECEIPT_PARSE_FAILED",
    "message": "Could not read this receipt. Please try again or enter it manually."
  }
}
```

Authenticated errors also include a request ID:

```json
{
  "error": {
    "code": "AUTH_REQUIRED",
    "message": "Sign in with Google to continue."
  },
  "requestId": "android-request-id"
}
```

## MVP authenticated cost boundary

`POST /v2/ai/jobs` has the same request/response contract as
`POST /v1/expenses/interpret`. `POST /v2/receipts/parse` has the same request/response
contract as `POST /v1/receipts/parse`.

Both v2 routes require a valid Firebase ID token in `Authorization: Bearer <token>`. The
Worker verifies RS256, key ID, issuer, audience, subject, issued-at, and expiry. Email claims
are not required. App Check is observed first and may be enforced per environment.

Manual `POST /v1/expenses`, guest API reads, and guest web access remain anonymous. After the
authenticated Android rollout, legacy anonymous AI/receipt routes return
`401 AUTHENTICATED_V2_REQUIRED`.

## Friends-ready account foundation

Account activation is optional and does not gate AI/receipt calls. All account routes require
Google-backed Firebase authentication and App Check. PostgreSQL maps Firebase `sub` to an
internal UUID; requests never accept a UID, email, or Google photo URL from Android. Google photo
synchronization uses the verified server-side `picture` claim, validates and copies changed
content into private R2, and exposes only the Split Pay avatar endpoint. Removing a photo persists an
automatic-sync opt-out; `POST /v2/profile/avatar/google-import` explicitly opts back in.

```http
GET    /v2/account
POST   /v2/account/bootstrap
GET    /v2/profile
PATCH  /v2/profile
PUT    /v2/profile/character
GET    /v2/usernames/:username/availability
GET    /v2/profile/avatar
POST   /v2/profile/avatar/google-import
DELETE /v2/profile/avatar
DELETE /v2/account
POST   /v2/account/deletion/cancel
```

Bootstrap contains `displayName`, normalized `username`, the legacy-compatible
`importGooglePhoto` field, and the current Terms/Privacy versions. The server treats verified
Google-photo synchronization as enabled for every newly activated account regardless of that
legacy field and the setup UI discloses its Friends visibility. Bootstrap, Google-photo import, and deletion require an
`Idempotency-Key`; profile updates require `If-Match`. Deletion additionally requires recent
Google authentication and the literal confirmation `DELETE`.

`PUT /v2/profile/character` takes `{ "character": "BOO" | "PUFF" | "ROSIE" | "NOVA" | "TRI" |
"LOVEY" | "CLOVER" | "GUM" | null }` and returns the profile; `null` goes back to the character
the app derives from the account. It needs no `If-Match` (last write wins). The profile and every
person the server returns (friends, requests, invites, blocked users, balances, group members,
contact matches and Activity actors) carry nullable `character` (Redesign v2 Phase 5).

`GET /v2/account` returns `ACTIVATION_REQUIRED`, `READY`, or `DELETION_PENDING`. Stable errors
include `ACCOUNT_ACTIVATION_REQUIRED`, `ACCOUNT_DELETION_PENDING`, `USERNAME_UNAVAILABLE`,
`PROFILE_VERSION_CONFLICT`, `RECENT_AUTHENTICATION_REQUIRED`, and `DATABASE_UNAVAILABLE`.

## Friends API

Friends routes require an active Split Pay account, Firebase authentication, App Check, and the
`ACCOUNT_FOUNDATION_ENABLED` and `FRIENDS_ENABLED` flags. Collection routes use opaque keyset
cursors and return `{ "items": [], "nextCursor": null }`. Request pages additionally return the
exact `pendingIncomingCount`.

```http
GET    /v2/friends?cursor=<opaque>&limit=<1..100>
GET    /v2/friend-requests?direction=incoming|outgoing&cursor=<opaque>&limit=<1..100>
POST   /v2/friend-requests
POST   /v2/friend-requests/:requestId/accept
POST   /v2/friend-requests/:requestId/decline
DELETE /v2/friend-requests/:requestId
DELETE /v2/friends/:userId
GET    /v2/blocks?cursor=<opaque>&limit=<1..100>
POST   /v2/blocks
DELETE /v2/blocks/:userId
POST   /v2/friend-invites
GET    /v2/friend-invites/:token
POST   /v2/friend-invites/:token/accept
POST   /v2/friend-invites/:token/decline
GET    /v2/users/search?username=<exact-normalized-value>
GET    /v2/users/:userId/avatar
```

Request and block creation bodies are respectively
`{ "recipientUserId": "uuid" }` and `{ "userId": "uuid" }`. All social mutations require an
`Idempotency-Key`; action endpoints accept an empty object or no body. Reusing a key with the same
validated payload returns its stored response, while reusing it with a different payload returns
`409 IDEMPOTENCY_KEY_REUSED`.

Exact search returns `{ "result": null }` or one public profile containing only user ID, username,
display name, authenticated avatar URL, relationship state, and nullable `pendingRequestId`.
The pending ID is populated only when the authenticated viewer is that active request's requester
or recipient; unrelated viewers receive `null`. Search never reveals blocked, deleted, or
otherwise protected account existence. Defaults are 30 searches/minute, 20 friend requests/day,
10 invitations/day, and a 2,000-friend safety limit.

Invitation creation returns the 32-byte base64url token and `https://setry.app/i/{token}` once.
Only its SHA-256 hash is stored. An idempotent replay reports `tokenAlreadyReturned` without the raw
token. Public `GET /i/{token}` is a generic no-store install landing page; inviter profile data is
available only through authenticated `GET /v2/friend-invites/:token`.

Stable social errors include `FRIENDS_DISABLED`, `INVALID_CURSOR`, `RATE_LIMITED`,
`RELATIONSHIP_NOT_FOUND`, `REQUEST_COOLDOWN_ACTIVE`, `FRIEND_LIMIT_REACHED`,
`INVITE_UNAVAILABLE`, `IDEMPOTENCY_KEY_REQUIRED`, and `IDEMPOTENCY_KEY_REUSED`.

## POST /v2/expenses

This route requires an active Split Pay account and `V2_EXPENSES_ENABLED`. It accepts the existing
finalized immutable expense snapshot plus identity fields on every participant:

```json
{
  "id": "local-participant-reference",
  "linkedUserId": "uuid-or-null",
  "displayNameSnapshot": "Dana",
  "source": "SELF|FRIEND|REGISTERED_GUEST|SAVED_LOCAL_NAME|MANUAL_GUEST",
  "creationOrder": 0
}
```

Only `SELF` may link to the authenticated account and only `FRIEND` may link to another active
mutual friend. Guest sources must use `linkedUserId: null`. The Worker revalidates all money,
allocation, payer, summary, linked-identity, and four-letter guest-passcode invariants inside the
save transaction. The mutation requires `Idempotency-Key` and returns the existing shape:

```json
{
  "expenseId": "immutable-expense-reference",
  "shareId": "random-base62-id",
  "shareUrl": "https://setry.app/e/random-base62-id"
}
```

An ineligible linked participant returns `409 LINKED_PARTICIPANT_NOT_ELIGIBLE` with only local
participant references in `error.details.participantRefs`; account UUIDs are not echoed. The
authoritative snapshot and normalized participants are written to PostgreSQL, never dual-written
to D1. Guest share reads check active PostgreSQL v2 expenses first, then anonymous D1 v1 expenses.

## Activity and authenticated expense reads

These routes require an active Split Pay account plus `ACTIVITY_ENABLED` (and
`V2_EXPENSES_ENABLED` for expense detail):

```http
GET  /v2/activity?cursor=<opaque>&limit=<1..100>
POST /v2/activity/seen
GET  /v2/expenses/:expenseId
```

The feed response contains `items`, nullable `nextCursor`, exact `unreadCount`, and nullable opaque
`markSeenCursor`. Supported event types are `EXPENSE_CREATED`, `FRIEND_REQUEST_RECEIVED`, and
`FRIENDSHIP_CREATED`. Events contain safe actor/reference metadata only. Social actors are filtered
through current block/deletion policy; stale targets are non-actionable or resolve to an active
friend when valid.

An `EXPENSE_CREATED` note's `expense` has `title`, `amountMinor`, `currency`, `date`
(`YYYY-MM-DD`), nullable `groupName`, `paidBy: { displayName, isYou }` and `you: { kind:
"LENT" | "BORROWED" | "NOT_INVOLVED", amountMinor }` (what others owe you from it, or your share
when someone else paid). A payment note's `payment` has nullable `groupName`.

Seen requests contain the returned `cursor` and require `Idempotency-Key`. The account watermark
advances monotonically to that cursor and never marks later events. Authenticated expense detail is
available only to the owner or a linked registered participant and returns the immutable saved
snapshot, server metadata, and viewer role. It excludes passcodes, hashes, share tokens, and guest
credentials.

## Balances, payments, contacts, and push (Redesign v2 Phase 3)

All routes need a signed-in active account and `ACCOUNT_FOUNDATION_ENABLED`, `FRIENDS_ENABLED`,
and `V2_EXPENSES_ENABLED`. Mutations need an `Idempotency-Key`. Money is integer minor units;
no money moves through Split Pay. Sign: positive `amountMinor` means the friend owes you.

`GET /v2/balances?currency=EUR` — the user's default currency for converted totals (default USD).

```json
{
  "displayCurrency": "EUR",
  "rateDate": "2026-12-15",
  "friends": [
    {
      "userId": "uuid", "displayName": "Jaime", "username": "jaime", "avatarAvailable": true,
      "lastExpenseTitle": "Taxi from airport",
      "balances": [{ "currency": "USD", "amountMinor": -2400 }],
      "total": { "currency": "EUR", "amountMinor": -2045, "approximate": true }
    }
  ],
  "overall": { "currency": "EUR", "owedToYouMinor": 6200, "youOweMinor": 2045, "approximate": true }
}
```

`total` and `overall` are null when a needed exchange rate is missing. Only active, unblocked
friends are listed; balances come only from signed-in expenses where both people are linked.

`GET /v2/balances/:friendUserId?currency=EUR` — `friend`, `balances`, `total`, and `entries`
(newest first, up to 200): expenses `{ "kind": "EXPENSE", "id", "title", "date", "occurredAt",
"currency", "amountMinor" }` and payments `{ "kind": "PAYMENT", "id", "direction":
"YOU_PAID" | "THEY_PAID", "recordedByYou", "amountMinor", "currency", "method": "CASH" |
"BANK_TRANSFER", "status": "RECORDED" | "CONFIRMED" | "UNDONE" | "NOT_RECEIVED", "occurredAt",
"display": { "currency", "rateScaled" } | null }`, and `nextReminderAt` (ISO time when the next
reminder may be sent, or null when one may be sent now). Not a friend or blocked: 404.

`POST /v2/payments`

```json
{ "friendUserId": "uuid", "direction": "YOU_PAID", "amountMinor": 2400, "currency": "USD",
  "method": "CASH", "displayCurrency": "EUR" }
```

Returns `201 { "payment": { ... } }`. A payment settles one currency and may not exceed what is
owed in that currency and direction (`409 PAYMENT_EXCEEDS_BALANCE`). It counts immediately. The
display rate is frozen on the payment.

`POST /v2/payments/:id/undo` (the recorder), `/confirm` (the other person), `/not-received`
(the other person, when they are the receiver). Only a `RECORDED` payment can change
(`409 PAYMENT_ALREADY_RESOLVED`); otherwise `403 PAYMENT_ACTION_NOT_ALLOWED`. Each change sends a
note to the other person in Activity (`PAYMENT_RECORDED`, `PAYMENT_CONFIRMED`, `PAYMENT_UNDONE`,
`PAYMENT_NOT_RECEIVED`, with `target.kind = "PAYMENT"` and a `payment` object).

`GET` / `PUT /v2/settings/discoverability` `{ "enabled": true }` — opt in to being found by
contacts. Needs a verified Google email and the `CONTACT_DISCOVERY_KEY` secret; only a keyed
digest is stored.

`POST /v2/contacts/matches` `{ "emailHashes": ["<sha256 hex of trimmed, lowercased email>"] }` —
up to 1000 hashes, rate-limited per day. Returns `{ "matches": [{ "userId", "displayName",
"username", "avatarAvailable", "isFriend" }] }`. Hashes are compared in memory and never stored.

`PUT /v2/push-devices/:deviceId` `{ "fcmToken": "..." }` and `DELETE /v2/push-devices/:deviceId` —
register or remove this device for push notifications. A token moves with its device to the
account that registered it last.

`POST /v2/balances/:friendUserId/reminders` (no body) — sends the friend a push reminder. Only
when the friend owes you in at least one currency (`409 NOTHING_OWED`), at most once per friend
per 24 hours (`429 REMINDER_TOO_SOON`), never automatic, push only (no Activity note, email or
SMS). Returns `201 { "reminder": { "sentAt", "nextReminderAt" } }`.

Push delivery: `PAYMENT_RECORDED` (to the other person, while still `RECORDED`),
`PAYMENT_NOT_RECEIVED` (to the recorder) and `PAYMENT_REMINDER` (with what is owed at send time)
are sent from the outbox through FCM HTTP v1, at most once, never inline in a request. Each
notification carries `data.friendUserId` (and `data.paymentId` for payments); the app opens that
friend's balance. Notifications older than 24 hours are dropped; FCM `UNREGISTERED` tokens are
deleted.

## Groups (Redesign v2 Phase 4)

Same gates as balances. Only active members read or change a group; anything else is
`404 GROUP_NOT_FOUND`. Balances inside a group are per pair and never simplified: they come from
the group's expenses (each linked person owes the payer their share) and the payments recorded
in the group. `currency` is the display currency for converted totals (default `USD`).

`GET /v2/groups?currency=EUR` — your active groups, most recently updated first:

```json
{ "displayCurrency": "EUR", "rateDate": "2026-12-15",
  "groups": [{ "id": "uuid", "name": "Trip to Paris", "kind": "TRIP", "memberCount": 5,
               "updatedAt": "…", "balances": [{ "currency": "EUR", "amountMinor": 8650 }],
               "total": { "currency": "EUR", "amountMinor": 8650, "approximate": false } }],
  "overall": { "currency": "EUR", "owedToYouMinor": 8650, "youOweMinor": 0, "approximate": false } }
```

Positive amounts mean others owe you. An empty `balances` list means settled. `total` and
`overall` are `null` when a rate is missing.

`POST /v2/groups?currency=EUR` `{ "name": "Trip to Paris", "kind": "TRIP", "memberUserIds": ["uuid"] }`
— `kind` is `TRIP`, `FLAT`, `DINNER`, `GIFT` or `OTHER`; the name is trimmed, 1–60 characters;
up to 50 members. You can add only your active friends who have not blocked you
(`409 GROUP_MEMBER_NOT_ELIGIBLE`). Idempotent. Returns `201` with the group detail.

`GET /v2/groups/:groupId?currency=EUR` — the group detail:

```json
{ "displayCurrency": "EUR", "rateDate": "…",
  "group": { "id", "name", "kind", "createdAt", "spent": [{ "currency", "amountMinor" }],
             "members": [{ "userId", "displayName", "username", "avatarAvailable", "isYou", "isFriend" }] },
  "yourBalances": [{ "currency", "amountMinor" }], "yourTotal": { "currency", "amountMinor", "approximate" },
  "withMembers": [{ "userId", "displayName", "balances": [...], "total": {...} }],
  "betweenOthers": [{ "debtorUserId", "debtorName", "creditorUserId", "creditorName", "currency", "amountMinor" }],
  "expenses": [{ "id", "title", "date", "occurredAt", "currency", "totalMinor",
                 "paidBy": { "userId", "displayName", "isYou" },
                 "you": { "kind": "LENT | BORROWED | NOT_INVOLVED", "amountMinor" } }] }
```

Members come first as you, then by when they joined. Members who are not your friends are listed
by name.

`POST /v2/groups/:groupId/members` `{ "userIds": ["uuid"] }` — any member adds their own friends
(or adds back someone who left). Returns `200` with the group detail. Each added person gets a
`GROUP_MEMBER_ADDED` Activity note (`target.kind = "GROUP"`, `group: { "id", "name" }`).

`POST /v2/groups/:groupId/leave` — only when your balance in the group is zero in every currency
(`409 GROUP_BALANCE_NOT_SETTLED`). Returns `{ "left": true, "groupDeleted": false }`; the group is
marked deleted when its last member leaves.

`POST /v2/expenses` accepts `"groupId": "uuid"`. You must be an active member, and every linked
person must be an active member too (`409 LINKED_PARTICIPANT_NOT_ELIGIBLE`). A member who is not
your friend uses `"source": "GROUP_MEMBER"`, which is allowed only in a group expense. Every
member can open a group expense with `GET /v2/expenses/:expenseId`.

`POST /v2/payments` accepts `"groupId": "uuid"`. Then `friendUserId` may be any member, friend
or not, and the limit is what is owed between the two of you in that group.

## Email-code sign-in (Redesign v2 Phase 6.1)

Two routes let a person sign in with an email address and a 6-digit code. They need App Check
(per environment) but no Firebase session, and answer `503 EMAIL_SIGN_IN_DISABLED` until
`EMAIL_SIGN_IN_ENABLED` is `"true"`.

`POST /v2/auth/email-code` with `{"email": "olha@example.com"}` sends a code by Resend and
answers `202 {"expiresInSeconds": 600, "resendAfterSeconds": 60}`.

- The address is trimmed and lowercased; a bad one gets `400 INVALID_EMAIL`.
- A new code replaces the pending one and resets its tries.
- Limits: one code a minute and 10 a day per address, 10 a minute and 50 a day per network
  (`CF-Connecting-IP`); over a limit gets `429 RATE_LIMITED`.
- If Resend fails the code is removed and the answer is `502 EMAIL_SIGN_IN_UNAVAILABLE`.

`POST /v2/auth/email-code/verify` with `{"email": "...", "code": "123456"}` answers
`200 {"customToken": "..."}`. The app signs in to Firebase with it
(`signInWithCustomToken`) and uses Firebase ID tokens from then on.

- A wrong code: `400 EMAIL_CODE_INVALID` with `"details": {"attemptsLeft": n}`.
- Expired (10 minutes), used, missing, or the fifth wrong try: `400 EMAIL_CODE_EXPIRED`.
- 30 checks a minute per network.

The custom token is for the Firebase user with that email: the existing one (a person who signed
up with Google gets the same account), or a new one created with the email marked verified. A
disabled Firebase user gets `403 ACCOUNT_DISABLED`. The Worker accepts ID tokens whose
`sign_in_provider` is `custom` only when `email_verified` is true.

The Worker stores neither the address nor the code: the `email_sign_in_codes` table keeps keyed
HMACs (secret `EMAIL_CODE_KEY`) with the expiry and failed tries. Secrets: `EMAIL_CODE_KEY`,
`RESEND_API_KEY`, and the existing `FIREBASE_SERVICE_ACCOUNT_EMAIL` /
`FIREBASE_SERVICE_ACCOUNT_PRIVATE_KEY`, whose service account also needs the Firebase
Authentication Admin role. Variable: `EMAIL_CODE_FROM`, a sender on a domain verified in Resend.

## PRO and the free Describe it allowance (Redesign v2 Phase 7)

Receipt scan (`POST /v2/receipts/parse`) needs PRO. Describe it (`POST /v2/ai/jobs`) is free
for `FREE_DESCRIBES_PER_MONTH` sessions (default 5) each UTC calendar month, then needs PRO.
Both checks are on only while `PRO_GATING_ENABLED` is `"true"`; with it off these routes work
as before for every signed-in person. While on, they need an active account like other v2
routes (`409 ACCOUNT_ACTIVATION_REQUIRED` otherwise).

- Without PRO, a scan gets `402 PRO_REQUIRED` with `"details": {"feature": "SCAN"}`.
- Describe it counts each new `sessionId` as one use. Clarification calls in the same session
  cost nothing more, up to 11 calls a session (`429 RATE_LIMITED` after). A missing or invalid
  `sessionId` gets `400 INVALID_INPUT`.
- With no uses left: `402 FREE_LIMIT_REACHED` with
  `"details": {"feature": "DESCRIBE", "freePerMonth": 5, "resetsAt": "2027-01-01T00:00:00.000Z"}`.
- A call whose AI work fails (any non-2xx answer) gives its use back.

`GET /v2/entitlements` answers:

```json
{
  "gatingEnabled": true,
  "pro": { "active": false, "source": null, "productId": null, "expiresAt": null },
  "scan": { "allowed": false },
  "describe": {
    "freePerMonth": 5,
    "usedThisMonth": 2,
    "remaining": 3,
    "resetsAt": "2027-01-01T00:00:00.000Z"
  }
}
```

`remaining` is `null` when there is no limit (PRO, or gating off). `source` is `MANUAL` or
`REVENUECAT`. PRO is active while its status is `ACTIVE` and `expiresAt` is null or later than
now. The app uses this only to decide what to show; the Worker checks again on every call.

Tables (migration `0011`): `entitlements` (one `pro` row per person) and `ai_usage_sessions`
(one row per Describe it session per month, keyed by a SHA-256 of the `sessionId`). Until
purchases arrive (Phase 7e), `scripts/set-pro.sh <username> on|off|status` grants PRO by hand
on the dev database.

### POST /v2/webhooks/revenuecat (Phase 7e)

Server to server, from RevenueCat only: no App Check and no Firebase session. The request must
carry `Authorization: Bearer <REVENUECAT_WEBHOOK_SECRET>` (a Worker secret; set the same value as
the webhook's Authorization header in RevenueCat). Without the secret the route answers 503
`FEATURE_DISABLED`; a wrong header gets 401 `UNAUTHORIZED`.

- The app logs in to RevenueCat with the Split Pay account id, so `app_user_id` is `users.id`.
  Anonymous RevenueCat ids, unknown accounts, `TEST` events and other entitlements change nothing.
- Purchases, renewals, cancellations, billing issues and the like set the account's REVENUECAT
  PRO row to ACTIVE until `expiration_at_ms`; `EXPIRATION` ends it; `TRANSFER` moves it.
- The trip pass (`REVENUECAT_TRIP_PASS_PRODUCT_ID`, default `pro_trip_pass`) is a one-time Play
  product: 30 days from purchase, added on top of a pass still running; a refund ends it.
- Each event id is applied once (RevenueCat retries until it gets a 200); an event older than the
  one behind the row is ignored. Sandbox events count only where `REVENUECAT_ALLOW_SANDBOX` is
  `"true"`.
- Manual grants (`scripts/set-pro.sh`) are a separate row and are never touched by webhooks.
  Someone has PRO while any row is active.

Response: `200 { "applied": true }` or `200 { "applied": false, "reason": "TEST" | "SANDBOX" |
"NO_ACCOUNT" | "OTHER_ENTITLEMENT" | "IGNORED_TYPE" | "DUPLICATE" }`.

## GET /health

Purpose:

Verify Worker is running.

Response:

```json
{
  "ok": true
}
```

## POST /v1/receipts/parse

Purpose:

Parse a receipt image through OpenAI and return structured receipt JSON.

Android request:

```json
{
  "imageBase64": "base64-image-data",
  "mimeType": "image/jpeg",
  "localeHint": "en",
  "currencyHint": "EUR"
}
```

Response:

```json
{
  "merchantName": "Bella Roma",
  "transactionDate": "2026-06-15",
  "currency": "EUR",
  "items": [
    {
      "name": "Pasta",
      "quantity": 2,
      "unitPriceMinor": 1800,
      "totalPriceMinor": 3600,
      "confidence": 0.92,
      "candidatesMinor": [3600, 3500],
      "needsReview": false
    }
  ],
  "fees": [
    {
      "type": "TAX",
      "label": "Tax",
      "amountMinor": 600
    },
    {
      "type": "TIP",
      "label": "Tip",
      "amountMinor": 1100
    }
  ],
  "subtotalMinor": 10350,
  "totalMinor": 12050,
  "confidence": 0.92,
  "corrections": [
    {
      "field": "items[0].totalPriceMinor",
      "itemName": "Pasta",
      "fromMinor": 3500,
      "toMinor": 3600,
      "reason": "Corrected to match printed subtotal."
    }
  ],
  "reviewWarnings": []
}
```

Fee types:

```text
TAX
TIP
SERVICE_FEE
DISCOUNT
OTHER
```

Validation requirements:

- imageBase64 required
- mimeType required
- image size limit required
- items array required
- totalMinor required
- currency required or inferred
- all money values returned in minor units
- item totals must be reconciled against subtotal when possible
- ambiguous item prices should include candidate minor-unit totals
- automatic corrections must be returned in `corrections`

Client behavior:

- Parsed receipt must be editable by the user.
- Parse failure must allow retry or manual fallback.
- Parse corrections should be shown as non-blocking review notes.

## POST /v1/expenses/interpret

Purpose:

Interpret an English expense description or clarification into a structured fact snapshot. The endpoint is stateless; Android owns session persistence, clarification question copy, readiness, defaults, calculations, and final validation.

Limits:

- Original description: 4,000 characters.
- Clarification answer: 1,000 characters.
- Session: 10 clarification turns including the active turn.
- Language: `en` only for v1.

Request shape:

```json
{
  "schemaVersion": 1,
  "sessionId": "session-123",
  "requestId": "request-456",
  "language": "en",
  "locale": "en-US",
  "defaultCurrency": "USD",
  "personalName": null,
  "description": "Dana paid $48 for dinner with Lee. Split everything equally.",
  "activeClarification": null,
  "clarificationHistory": [],
  "priorExtraction": null
}
```

Send `personalName` only while resolving a self-reference. `activeClarification`, history, and prior extraction allow the Worker to return a complete merged extraction without storing a server session.

Response shape:

```json
{
  "schemaVersion": 1,
  "requestId": "request-456",
  "extraction": {
    "title": "Dinner",
    "transactionDate": null,
    "currency": "USD",
    "totalMinor": 4800,
    "pricingMode": "TotalOnly",
    "participants": [
      { "ref": "person-dana", "name": "Dana", "isSelf": false },
      { "ref": "person-lee", "name": "Lee", "isSelf": false }
    ],
    "payerParticipantRef": "person-dana",
    "items": [],
    "fees": [],
    "splitEverythingEqually": true,
    "provenance": [
      { "path": "totalMinor", "source": "Explicit", "needsReview": false, "reason": null }
    ],
    "warnings": []
  }
}
```

Worker rules:

- Use the configured Responses API model, defaulting to `gpt-4.1-mini`.
- Use strict Structured Outputs: required nullable fields, `additionalProperties: false`, and explicit refusal/incomplete handling.
- Extract explicit or clarified facts only. Never invent money, prices, people, payer, currency, or split intent.
- Preserve stable participant/item/fee references and merge clarification output without dropping unrelated prior facts.
- Perform deterministic semantic validation after parsing. One repair request is allowed before returning `INVALID_INTERPRETATION`.
- Never log descriptions, answers, transcripts, prompts, or model output. Safe logs contain only request ID, status, latency, character counts, turn counts, and safe codes.

Safe error codes:

```text
INVALID_INPUT
INPUT_TOO_LARGE
UNSUPPORTED_LANGUAGE
RATE_LIMITED
UPSTREAM_TIMEOUT
UPSTREAM_UNAVAILABLE
UPSTREAM_INCOMPLETE
INTERPRETATION_REFUSED
INVALID_INTERPRETATION
```

## POST /v1/expenses

Purpose:

Save a finalized immutable expense and return a share link.
New shared expenses require an app-generated four-letter guest passcode.

Schema v1 request shape (receipt scan, manual entry, and itemized AI expenses):

```json
{
  "schemaVersion": 1,
  "title": "Dinner at Bella Roma",
  "receipt": {},
  "participants": [
    { "id": "participant_1", "name": "Dana", "creationOrder": 0 },
    { "id": "participant_2", "name": "Lee", "creationOrder": 1 }
  ],
  "payerParticipantId": "participant_1",
  "itemAssignments": [],
  "feeAllocations": [],
  "summary": {},
  "guestAccess": {
    "passcode": "KTRQ"
  }
}
```

Schema v2 is used only for total-only AI expenses:

```json
{
  "schemaVersion": 2,
  "title": "Coffee catch-up",
  "receipt": {
    "merchantName": "Coffee catch-up",
    "transactionDate": "2026-07-16",
    "currency": "USD",
    "pricingMode": "TOTAL_ONLY",
    "items": [],
    "descriptiveItems": [
      { "id": "detail_1", "name": "Coffee and pastries", "quantity": null }
    ],
    "fees": [],
    "subtotalMinor": 1001,
    "totalMinor": 1001
  },
  "participants": [
    { "id": "participant_1", "name": "Dana", "creationOrder": 0 },
    { "id": "participant_2", "name": "Lee", "creationOrder": 1 }
  ],
  "payerParticipantId": "participant_1",
  "itemAssignments": [],
  "baseAllocation": {
    "mode": "EQUAL",
    "shares": [
      { "participantId": "participant_1", "amountMinor": 501 },
      { "participantId": "participant_2", "amountMinor": 500 }
    ]
  },
  "feeAllocations": [],
  "summary": {},
  "guestAccess": { "passcode": "KTRQ" }
}
```

Schema v2 rules:

- Require at least two participants and a payer in that participant set.
- Require `TOTAL_ONLY`, no priced items, no item assignments, and an equal base allocation covering every participant once.
- Base shares sum to `totalMinor - sum(signed fee/discount amounts)` and may differ by at most one remainder cent.
- D1 is unchanged because the immutable payload is stored as JSON.

Guest access request rules:

- Android generates `guestAccess.passcode` before save.
- Passcode format is exactly four letters after normalization.
- Normalize by trimming whitespace and uppercasing.
- Do not put the passcode in the share URL.
- Do not store plaintext passcodes in D1.
- Existing rows without passcode metadata remain public for backward compatibility.

Response:

```json
{
  "expenseId": "expense_123",
  "shareId": "A8xQ2Lm9",
  "shareUrl": "https://setry.app/e/A8xQ2Lm9"
}
```

Backend rules:

- Generate expense ID server-side.
- Generate share ID server-side.
- Share ID must be random, URL-safe, unique, and hard to guess.
- Store finalized payload JSON in D1.
- Store guest passcode as a salted hash outside `payload_json`.
- Do not return the plaintext passcode from the Worker; Android already has the generated value.
- Payload is immutable for MVP.
- Accept both schema v1 and v2. Deploy this backward-compatible Worker before releasing the Android client.

## GET /v1/expenses/:shareId

Purpose:

Fetch finalized expense by share ID.

Auth:

For rows with passcode metadata, require either:

- A valid remembered guest-access cookie set by `POST /e/:shareId/access`.
- A valid `X-Setry-Guest-Passcode` header.

Rows without passcode metadata remain public legacy rows.

Response:

```json
{
  "schemaVersion": 1,
  "expenseId": "expense_123",
  "shareId": "A8xQ2Lm9",
  "title": "Dinner at Bella Roma",
  "receipt": {},
  "participants": [],
  "payerParticipantId": "participant_1",
  "itemAssignments": [],
  "feeAllocations": [],
  "summary": {},
  "createdAt": "2026-06-15T12:00:00Z"
}
```

Missing expense:

```http
404 Not Found
```

Missing or invalid passcode:

```http
401 Unauthorized
```

Repeated failed passcode attempts:

```http
429 Too Many Requests
```

Do not reveal whether the share ID exists when returning passcode errors.

## POST /e/:shareId/access

Purpose:

Verify the four-letter guest passcode for the web guest view and remember successful access.

Request:

Use an HTML form post from the guest gate.

```http
passcode=KTRQ
```

Success behavior:

```http
303 See Other
Set-Cookie: setry_guest_access=...
Location: /e/:shareId
```

Cookie requirements:

- HttpOnly.
- Secure in non-local environments.
- SameSite=Lax.
- Signed or otherwise tamper-resistant.
- Scoped narrowly enough that one share does not automatically unlock unrelated shares.
- Short-lived but practical for demo use; recommended MVP duration is 7 days.

Failure behavior:

- Render the passcode gate again with a safe inline error.
- Count failed attempts for rate limiting.
- Return `429` with a safe message when locked out.

Rate limiting:

- Track failures by share ID and a privacy-preserving client key.
- Recommended MVP threshold: 5 failed attempts per 10 minutes.
- Reset or decay failures after successful verification or timeout.

## GET /e/:shareId

Purpose:

Render read-only guest web page.

Requirements:

- No login.
- For new shares, require the four-letter passcode before showing expense details.
- Remember successful access with the guest-access cookie.
- Legacy no-passcode rows remain public.
- Mobile-friendly.
- Read-only.
- Styling from the Figma design system (`docs/design/figma/tokens.md`).
- Show everyone balances.
- Show transparent person-level breakdown.

Page sections:

- Expense title
- Merchant/date/total
- Payer
- Settlement summary
- Participant breakdown as the primary interaction
- Expandable participant details
- Per-person item shares with split method labels
- Total-only “Overall total split” shares and unpriced descriptive items for schema v2
- Per-person fee allocations with allocation method labels
- Per-person discount credits
- Paid amount, total share, and net settlement result
- Powered by Split Pay

Guest gate sections:

- Split Pay brand
- Short prompt to enter the four-letter code from the share message
- Four-letter passcode input
- Submit button
- Safe inline error or lockout message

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

Passcode migration for an existing database:

```sql
ALTER TABLE expenses ADD COLUMN guest_passcode_hash TEXT;
ALTER TABLE expenses ADD COLUMN guest_passcode_salt TEXT;
```

Rate-limit storage can be D1 or another Worker-compatible store. D1 shape:

```sql
CREATE TABLE guest_access_attempts (
  share_id TEXT NOT NULL,
  client_key_hash TEXT NOT NULL,
  failed_count INTEGER NOT NULL DEFAULT 0,
  locked_until TEXT,
  updated_at TEXT NOT NULL,
  PRIMARY KEY (share_id, client_key_hash)
);
```

## Security requirements

- OpenAI API key only in Worker secret.
- Do not store receipt images for MVP.
- Do not log image payloads.
- Share IDs must be unguessable.
- New guest links must be passcode-gated.
- Guest passcodes are four letters, generated in Android, and shared separately from the URL.
- Store only salted passcode hashes in backend storage.
- Rate-limit repeated passcode failures.
- Successful guest access should be remembered with a secure cookie.
- Legacy links without passcode metadata remain public.
- Do not store phone numbers or emails for participants.
