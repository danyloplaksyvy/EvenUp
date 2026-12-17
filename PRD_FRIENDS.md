# Split Pay Friends Feature PRD

**Status:** Accepted product requirements  
**Target:** First production Friends release  
**Platform:** Native Android  
**Related:** `PRODUCTION_ARCHITECTURE.md`, `ARCHITECTURE.md`, `PRD_AUTHENTICATION_PROFILE.md`

## 1. Purpose

Friends exists to make recurring people faster to add to shared expenses. It is not a general social network.

The first release supports:

- mutual friendships created through accepted requests;
- exact username discovery;
- incoming and outgoing request management;
- one-time invitation links;
- friend removal and blocking;
- offline cached friend data;
- integration with the existing Choose People flow;
- continued support for manual guest participants.

## 2. Core product rules

1. Friendship is mutual and requires acceptance.
2. Email is never searchable.
3. Remote discovery is exact username lookup only.
4. Only the authenticated user and active mutual friends may be saved as linked expense participants.
5. A discoverable Split Pay user who is not a mutual friend is added to an expense as an unlinked guest.
6. Friendship and expense membership are separate concepts.
7. Removing or blocking a friend never rewrites historical expense snapshots.
8. Identity is never inferred from a matching display name or saved local name.
9. Existing local participant names remain supported.
10. Public social profiles show only avatar, display name, username, and relationship state.

## 3. Terminology

### Friend
A registered Split Pay user connected through an accepted mutual friendship.

### Registered participant
A participant linked to a Split Pay user account in a specific expense.

### Guest participant
An unlinked participant represented by a display-name snapshot.

### Saved local name
A device-local participant suggestion from the current expense flow.

### Invitation
A one-time token that resolves to a friend request from the inviter.

## 4. Participant identity

The expense participant model must support an optional linked account:

```kotlin
data class ExpenseParticipant(
    val participantId: ParticipantId,
    val linkedUserId: UserId?,
    val displayNameSnapshot: String,
    val source: ParticipantSource,
)

enum class ParticipantSource {
    SELF,
    FRIEND,
    REGISTERED_GUEST,
    SAVED_LOCAL_NAME,
    MANUAL_GUEST,
}
```

A `linkedUserId` is valid only for:

- the authenticated user; or
- an active mutual friend, validated again when the expense is saved.

A non-friend found through username search may be added as a guest:

```text
Setry user found
→ Add as guest
→ linkedUserId = null
→ Show “Guest” or “Not linked”
→ Explain that they will not see the expense
→ Optionally send a friend request
```

If the request is accepted while the draft is open, the existing participant remains a guest. The friendship is used in future selections.

## 5. Navigation

Friends is the default/exit destination in the `Friends · Add · Activity` application shell.
Friends and Activity keep independent back stacks and screen state. Add is a centered action that
opens a transient expense flow over the current Friends or Activity destination. It is never a
selected tab. The bottom bar is hidden for the complete expense flow and focused sub-flows.

Friends sub-destinations are Requests, Friend Profile, Invite Share, Friend Invitation, and Blocked
Users. Profile opens from the avatar on either root and returns to its originating tab. An incoming
invitation App Link creates a Friends-root stack before opening Friend Invitation, so Back returns
to Friends. Signed-out Friends shows a contextual Google sign-in gate without restricting Add.

## 6. Friends screen

The Friends screen uses compact, Telegram-style list density expressed with Split Pay typography,
spacing, semantic colors, and accessibility behavior. It contains:

- one search field;
- friend list;
- invitation action;
- empty, loading, offline, refresh, pagination, and error states.

A friend row shows only:

- avatar;
- display name;
- username.

Friends are sorted by:

1. most recent saved expense containing that linked friend;
2. display name alphabetically;
3. stable user ID as tie-breaker.

Tapping a friend opens a lightweight profile with:

- Create expense, seeded with the current user and friend;
- Remove friend;
- Block user.

When an existing draft has meaningful content, Create expense offers Add to current expense,
Start new expense, or Cancel. It must never discard that draft silently.

Shared-expense history and balance statistics were out of scope for the Friends release.
Redesign v2 Phase 3 adds balances per friend and Settle up (`docs/REDESIGN_V2_PLAN.md`).

## 7. Search behavior

One field handles local and remote search.

### Local filtering

- Filter cached friends immediately.
- Match display name and username locally.
- Keep local results visible if remote lookup fails.

### Remote lookup

- Normalize valid username input.
- Debounce for 500 ms.
- Cancel the previous request.
- Perform exact lookup only.
- Ignore stale responses.
- Do not call the server for blank or invalid input.

Relationship-specific results:

| Relationship | UI state |
|---|---|
| Current user | You |
| Existing friend | Friends |
| Incoming request | Accept / Decline |
| Outgoing request | Requested / Cancel |
| Unconnected user | Add friend |
| Blocked relationship | No result |

Errors must not reveal whether a blocked, deleted, or protected account exists.

## 8. Friend requests

Users may send requests from username search, Choose People, invitation flows, or an allowed profile surface.

Rules:

- authenticated users only;
- no self-request;
- no duplicate pending request;
- no request when already friends;
- block rules apply in both directions;
- no custom request message;
- request mutations are idempotent.

Requests screen sections:

```text
Incoming
Outgoing
```

Incoming actions:

- Accept;
- Decline.

Outgoing actions:

- Cancel.

Declined, cancelled, and expired requests disappear from normal UI.

### Reciprocal requests

If Alice sends Bob a request while Bob already has a pending request to Alice, the backend transactionally creates one friendship and resolves the pending request. Two pending requests must never remain.

### Expiration and cooldown

- Pending requests expire after 30 days.
- After decline, the sender may retry after 14 days.
- Blocking overrides all cooldown behavior.

## 9. Request badge and refresh

The badge equals the number of pending incoming requests. Opening Requests does not clear it.

Until push notifications are implemented, refresh on:

- app foreground;
- Friends entry;
- Requests entry;
- pull-to-refresh;
- successful social mutation.

Continuous background polling is not allowed.

## 10. Invitations

Invitations are:

- one-time;
- intended for one recipient;
- high entropy;
- stored as hashes only;
- valid for 30 days;
- explicitly accepted or declined.

Flow for a recipient without Split Pay:

```text
Open link
→ Play Store / install landing
→ Install Setry
→ Authenticate
→ Restore invitation
→ Show inviter request
→ Accept or Decline
```

Friendship is never created automatically.

Invalid, expired, consumed, self-opened, or already-connected links show a safe unavailable or already-connected state.

Invitation creation opens a dedicated Invite Share screen immediately. That screen owns loading,
retry, success, expiry, and the case where an idempotent replay can no longer return the one-time
raw token. A successful link remains available in memory after the Android share chooser opens and
offers Copy link, Share link, and Create another link. Raw tokens are neither logged nor persisted.

## 11. Choose People integration

Recommended ordering:

```text
You
Recently used friends
Other friends
Saved local names
Add someone manually
```

Rules:

- authenticated user is added by default;
- authenticated user is selected as payer by default;
- user may remove themselves when creating an expense for others;
- selecting a friend creates a linked participant;
- selecting a non-friend Split Pay result creates a guest;
- selecting a saved name creates a guest;
- duplicate visible names remain separate and labelled by source;
- matching names never merge automatically.

If friendship is removed while a linked friend is selected in an unsaved draft:

- convert the participant immediately to a guest;
- clear `linkedUserId`;
- preserve the display-name snapshot and allocations;
- show Guest / Not linked.

## 12. Offline behavior

Readable offline:

- cached friends;
- cached incoming and outgoing requests;
- friend profiles;
- local filtering;
- selecting a cached friend for a local draft.

Unavailable offline:

- remote username lookup;
- request mutations;
- invitation creation or resolution;
- remove, block, or unblock;
- server refresh.

Social mutations are not queued in the first release.

## 13. Removing friends

Removal requires confirmation explaining that historical expenses remain accessible where the removed user is an explicit registered participant.

Removal:

- deletes the active friendship;
- preserves historical financial records;
- does not block future requests;
- updates local cache;
- converts linked participants in an open unsaved draft to guests.

## 14. Blocking

Blocking requires confirmation.

Blocking transactionally:

- removes friendship;
- cancels incoming requests;
- cancels outgoing requests;
- creates the block record;
- prevents discovery and future requests in both directions;
- prevents invitation-based relationship creation;
- removes the user from active Friends UI;
- preserves historical financial records.

Blocked Users settings allow unblocking. Unblocking does not restore friendship or requests.

## 15. Deleted accounts

When a friend deletes their account:

- remove them from active Friends UI;
- resolve active requests;
- preserve historical display-name snapshots and legally retained financial records;
- do not keep an active social-profile entry.

## 16. Backend contract

Existing endpoints remain the baseline:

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
POST   /v2/friend-invites
POST   /v2/friend-invites/:token/accept
GET    /v2/users/search?username=<exact-normalized-value>
```

Required additions or explicit contracts:

```http
GET  /v2/friend-invites/:token
POST /v2/friend-invites/:token/decline
GET  /v2/blocks?cursor=<cursor>
```

All routes require authentication except any narrowly scoped public invite-resolution endpoint needed for install handoff. Public resolution must not expose private profile data before authentication.

## 17. Data requirements

The existing `friend_requests`, `friendships`, and `blocked_users` tables remain authoritative.

Friend requests need expiration and cooldown support, for example:

```sql
expires_at TIMESTAMPTZ NOT NULL,
declined_cooldown_until TIMESTAMPTZ,
updated_at TIMESTAMPTZ NOT NULL
```

Invitation records contain:

- inviter ID;
- token hash;
- state;
- creation and expiration times;
- consumption time;
- accepting user ID where applicable.

Raw invitation tokens must never be stored.

A friend-usage projection may store `last_used_at` per owner/friend pair and should be updated from committed expense events.

## 18. Concurrency and authorization

Required guarantees:

- duplicate sends create at most one pending request;
- reciprocal sends converge to one friendship;
- accept/block races converge to blocked, with no active friendship;
- all social mutations use database transactions;
- retryable mutations use idempotency keys;
- friendship is validated when linking an expense participant;
- object UUID possession is never authorization;
- every lookup applies block policy.

## 19. Android architecture

Recommended modules:

```text
:domain:social:api / :domain:social:impl
:data:social:api / :data:social:impl
:feature:friends:api / :feature:friends:impl
```

Recommended use cases:

```text
ObserveFriendsUseCase
SearchFriendsLocallyUseCase
SearchUserByUsernameUseCase
SendFriendRequestUseCase
AcceptFriendRequestUseCase
DeclineFriendRequestUseCase
CancelFriendRequestUseCase
RemoveFriendUseCase
BlockUserUseCase
UnblockUserUseCase
CreateFriendInviteUseCase
ResolveFriendInviteUseCase
AcceptFriendInviteUseCase
DeclineFriendInviteUseCase
RefreshFriendsUseCase
SelectFriendForExpenseUseCase
```

Room stores account-scoped:

- friend profiles;
- relationship state;
- incoming and outgoing requests;
- last-used metadata;
- cursors;
- last successful sync time.

The existing saved-name repository remains device-local and separate.

## 20. Analytics

Record privacy-safe events:

```text
friends_screen_opened
requests_screen_opened
friend_search_started
friend_search_result
friend_search_no_result
friend_request_sent
friend_request_accepted
friend_request_declined
friend_request_cancelled
friend_removed
user_blocked
user_unblocked
invite_created
invite_shared
invite_opened
invite_accepted
invite_declined
friend_selected_for_expense
guest_selected_for_expense
```

Never record usernames, names, user IDs, request IDs, invite tokens, expense IDs, or emails.

## 21. Security requirements

- Rate-limit exact username lookup and request creation.
- Prevent enumeration through generic results.
- Use high-entropy invitation tokens and store hashes only.
- Enforce one-time invite consumption transactionally.
- Apply a high configurable backend friend limit with no visible normal-user cap.
- Keep account-scoped Room data isolated.
- Do not expose email or financial metadata.
- Do not infer identity from names.
- Audit sensitive mutations using request IDs and safe internal identifiers.

## 22. Acceptance criteria

- Friends are mutual and require acceptance.
- Local friend filtering is immediate.
- Remote exact lookup is debounced by 500 ms and stale-safe.
- Incoming and outgoing requests are visible.
- Reciprocal requests produce one friendship.
- Requests expire after 30 days and decline cooldown is 14 days.
- Invite install handoff restores an explicit Accept / Decline screen.
- Friends appear above saved local names in Choose People.
- Non-friends are added as guests and cannot see the expense.
- Removing or blocking never rewrites historical expenses.
- Cached friends and requests remain readable offline.
- Blocked users cannot discover or request each other.
- No contact permission is requested.
- Analytics contain no direct identifiers.

## 23. Authenticated recovery and exact-result actions

Firebase authentication and Split Pay account availability are separate states. A signed-in user
must never be sent back to Google because App Check, networking, or the account service failed.
Friends presents resolving, signed-out, profile-activation, ready/cached-offline,
deletion-pending, and typed unavailable states.

Development builds may identify missing App Check registration using a bounded diagnostic code.
Staging and production copy is generic. Retry refreshes the Firebase ID token, App Check token,
and `/v2/account` state without opening Google. Concurrent foreground, Profile, and Friends
resolution requests share one account call.

Exact username results include `pendingRequestId` only when the viewer is the requester or
recipient of that active pending request. This enables Accept/Decline for incoming results and
Cancel for outgoing results. Unrelated users receive `null`; blocks, deleted accounts, and hidden
profiles continue to return no result.
