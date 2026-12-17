# Friends Feature Implementation Instructions

**Source of truth:** `PRD_FRIENDS.md`  
**Architecture baseline:** `PRODUCTION_ARCHITECTURE.md`, `ARCHITECTURE.md`

Implement Friends only after the authenticated account foundation is available. Do not weaken existing authorization, local draft behavior, or guest sharing to accelerate this feature.

## 1. Mandatory product constraints

- Friends are mutual and require acceptance.
- Discovery is exact username only; email search and contacts are out of scope for this task.
  Redesign v2 Phase 3 adds opt-in contacts matching (`docs/REDESIGN_V2_PLAN.md`).
- Only self and active mutual friends may be linked to an expense account.
- A non-friend Split Pay user must be represented as an unlinked guest.
- Manual participants and saved local names remain supported.
- Never infer identity from matching names.
- Removing or blocking a friend must not rewrite historical expenses.
- Public profiles expose only avatar, display name, username, and relationship state.
- Social mutations require connectivity in the first release.

## 2. Delivery sequence

### Task 1 — Database migrations

Add or finalize:

- `friend_requests` with pending-pair uniqueness;
- `friendships` with canonical low/high user ordering;
- `blocked_users`;
- `friend_invites` with token hash, expiry, state, and consumption fields;
- request expiry and decline cooldown fields or equivalent policy storage;
- friend-usage projection for `last_used_at`, if backend-derived ordering is selected;
- indexes for incoming/outgoing request pages, friend pages, blocks, expiry cleanup, and invite-token hash lookup.

Migration requirements:

- work on an empty database and the previous production-like schema;
- use `TIMESTAMPTZ` in UTC;
- generate UUIDs server-side;
- never store raw invite tokens;
- include rollback or forward-fix instructions.

### Task 2 — Backend social module

Create or complete the modular Worker structure:

```text
backend/src/friends/
├── routes
├── services
├── repositories
├── policies
├── validation
└── models
```

Route handlers must remain thin. Put relationship rules, concurrency, and authorization in application services and policies.

Implement:

- exact username lookup with block policy and conservative rate limiting;
- cursor-paginated Friends list;
- incoming and outgoing request lists;
- send, accept, decline, and cancel request;
- reciprocal-request auto-accept;
- remove friend;
- block and unblock;
- blocked-users list;
- create, resolve, accept, and decline invite;
- expiration and cooldown handling;
- configurable high friend safety limit.

### Task 3 — Transaction and race handling

Every multi-row mutation must use one database transaction.

Required outcomes:

- duplicate sends create no more than one pending request;
- opposite-direction sends converge to one friendship;
- accept and block races converge to blocked with no active friendship;
- block removes friendship and resolves pending requests atomically;
- invite acceptance is one-time and idempotent;
- retries with the same idempotency key return the stored result;
- possession of request, invite, or user UUID is never sufficient authorization.

Insert outbox events inside the transaction. Do not publish directly to queues from the transaction.

### Task 4 — API contracts

Implement and document:

```http
GET    /v2/friends?cursor=<cursor>
GET    /v2/friend-requests?direction=incoming|outgoing&cursor=<cursor>
POST   /v2/friend-requests
POST   /v2/friend-requests/:id/accept
POST   /v2/friend-requests/:id/decline
DELETE /v2/friend-requests/:id
DELETE /v2/friends/:userId
POST   /v2/blocks
DELETE /v2/blocks/:userId
GET    /v2/blocks?cursor=<cursor>
POST   /v2/friend-invites
GET    /v2/friend-invites/:token
POST   /v2/friend-invites/:token/accept
POST   /v2/friend-invites/:token/decline
GET    /v2/users/search?username=<exact-normalized-value>
```

Use stable error codes and the common error envelope. Do not reveal blocked-user or protected-account existence.

### Task 5 — Android module setup

Add:

```text
:domain:social:api
:domain:social:impl
:data:social:api
:data:social:impl
:feature:friends:api
:feature:friends:impl
```

Follow existing API/implementation dependency rules. Feature modules must not depend on data implementation modules.

Recommended repository contracts:

```kotlin
interface FriendsRepository
interface FriendRequestsRepository
interface FriendInvitesRepository
interface BlockedUsersRepository
```

Network DTOs and Room entities must not escape data implementation modules.

### Task 6 — Room social cache

Store account-scoped:

- friends;
- incoming requests;
- outgoing requests;
- blocked users;
- relationship state;
- friend last-used time;
- pagination cursors;
- last successful synchronization time.

Requirements:

- scope every row by current internal Split Pay user ID;
- prevent cross-account data leakage;
- preserve cached read access offline;
- do not queue social mutations offline;
- reconcile first-page refreshes without duplicate rows.

### Task 7 — Friends UI

Build:

- the Friends/Activity two-tab shell with independent Navigation 3 stacks and centered Add action;
- Friends screen;
- Requests screen with Incoming and Outgoing sections;
- Friend Profile;
- dedicated Invite Share screen;
- Invitation resolution screen;
- Blocked Users screen.

Friends screen:

- compact avatar/action rows with subtle dividers and minimal card use;
- root-only bottom navigation and a Profile avatar in each root top bar;
- immediate local filtering;
- exact remote username lookup after 500 ms debounce;
- cancellation and stale-response protection;
- relationship-aware actions;
- pull-to-refresh;
- offline read-only state;
- sorting by latest linked-expense use, then alphabetically.

Requests:

- exact pending incoming count badge;
- Accept and Decline for incoming;
- Cancel for outgoing;
- expired/resolved requests removed from normal UI.

### Task 8 — Choose People integration

Extend the participant model with optional `linkedUserId` and explicit source.

Order suggestions as:

```text
You
Recently used friends
Other friends
Saved local names
Add someone manually
```

Required behavior:

- add authenticated user and select as payer by default;
- allow current user removal;
- selecting an active friend creates a linked participant;
- selecting a non-friend remote result creates a guest;
- explain that a guest will not see the expense;
- allow optional friend request without blocking the expense flow;
- keep saved names separate from friends even when text matches;
- never auto-link existing guests after friendship acceptance;
- convert a linked draft participant to guest if friendship is removed before save;
- preserve all assignments and display-name snapshots during conversion.

Before server save, validate that each non-self linked participant is still an active friend.

### Task 9 — Invitation handoff

Implement a one-time, 30-day invitation flow:

```text
Open link
→ install landing or Play Store when absent
→ authenticate
→ restore invitation
→ show inviter
→ Accept or Decline
```

Requirements:

- no automatic friendship;
- safe states for self-opened, expired, consumed, invalid, and already-connected links;
- App Link / web fallback;
- a dedicated share-link screen with retry, copy, share, create-another, expiry, and
  unrecoverable-idempotent-replay states;
- a development App Link association on the configured Workers.dev host and `setry.app` association
  for staging/production;
- optional short recovery code only if install handoff cannot be reliable;
- tokens never logged or persisted raw server-side.

### Task 10 — Refresh and synchronization

Without push notifications, refresh on:

- app foreground;
- Friends entry;
- Requests entry;
- pull-to-refresh;
- successful social mutations.

Do not continuously poll in the background.

### Task 11 — Analytics

Add privacy-safe events defined by `PRD_FRIENDS.md`.

Never attach:

- username;
- display name;
- email;
- user ID;
- request ID;
- invite token;
- participant or expense content.

### Task 12 — Accessibility and localization

- Support TalkBack and font scaling.
- Use explicit text for Friend, Guest, Requested, Accept, Decline, Remove, and Block states.
- Do not rely only on color or icons.
- Keep all user-facing strings in resources.
- Announce request badge and mutation-state changes accessibly.

## 3. Required tests

### Backend unit and integration tests

- exact username normalization;
- no email discovery;
- blocked-user non-discovery;
- duplicate request;
- reciprocal request;
- request expiry;
- decline cooldown;
- accept/decline/cancel authorization;
- accept/block race;
- block removes friendship and requests;
- unblock does not restore friendship;
- friend limit;
- invite expiry and one-time use;
- self-opened invite;
- invite accepted by concurrent requests;
- cursor pagination under concurrent inserts;
- idempotency key replay and mismatched payload;
- account deletion cleanup behavior.

### Android unit tests

- 500 ms debounce;
- stale response ignored;
- local results retained on remote failure;
- relationship-aware search state;
- friend/saved-name collision remains separate;
- non-friend becomes guest;
- friendship removal converts draft participant to guest;
- current user default participant and payer;
- offline mutations blocked;
- request badge count behavior;
- account-scoped cache isolation.

### UI tests

- Friends empty/content/offline states;
- incoming/outgoing request actions;
- invitation accept/decline states;
- remove confirmation;
- block confirmation;
- Choose People source labels;
- guest explanatory message;
- accessibility labels and focus order.

## 4. Definition of done

- All acceptance criteria in `PRD_FRIENDS.md` pass.
- Protected endpoints have positive and negative authorization tests.
- Race and duplicate-request tests pass.
- Room data cannot leak between accounts.
- Existing manual expense creation remains functional.
- Existing saved local participant names remain functional.
- Historical expense snapshots remain unchanged after profile, friendship, block, or deletion changes.
- Android builds and backend type checks/tests pass.
- No raw invitation token or personal search value appears in logs or analytics.

## 5. Recovery and UI hardening task

- Map account `401` to signed out and map App Check, network, service, invalid-response, and
  unknown failures to typed authenticated-unavailable states.
- Make `/v2/account` resolution single-flight and pass explicit credential refresh through the
  authenticated network client.
- Wait for Split Pay account resolution after Google succeeds before navigating to Friends or profile
  setup.
- Resolve on foreground and Friends entry; refresh social data only for Ready or cached Offline.
- Replace the Material bottom bar with the reusable flush Split Pay navigation components and an
  account-scoped cached incoming-request badge.
- Apply compact list treatment to Friends, Requests, Friend Profile, Invite Share, Invitation,
  and Blocked Users.
- Return authorized pending request IDs from exact search and cover direct Accept, Decline, and
  Cancel actions without exposing IDs to unrelated users.
- Run connected tests before the final APK install and App Check debug registration, because test
  installation may clear app data and rotate the per-install debug token.
