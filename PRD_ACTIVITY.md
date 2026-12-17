# Split Pay Activity PRD

**Status:** Accepted post-MVP delivery  
**Scope:** Authenticated, read-only activity and immutable expense detail

## 1. Product outcome

Activity gives an active Split Pay account one offline-readable place to understand recent expense and
social changes. It is part of the persistent `Friends · Add · Activity` shell. It is not a general
history browser, notification system, balance ledger, or editing surface.

## 2. Feed contract

The feed contains only:

- `EXPENSE_CREATED`, visible to the owner and linked registered participants;
- `FRIEND_REQUEST_RECEIVED`, visible to the recipient;
- `FRIENDSHIP_CREATED`, visible to both users.

Events contain safe identifiers and display metadata only. They never contain an email, guest
passcode, share credential, complete expense payload, or Google photo URL. Events are projected
after the originating transaction and projection failure never rolls back an expense or social
mutation.

Existing authenticated v2 expenses, recoverable incoming requests, and current friendship
milestones are backfilled. Existing accounts start with the backfilled watermark marked seen.

## 3. Experience

Friends is the start and exit tab. Activity has a separately saved Navigation 3 stack. Add is a
center action, is never selected, and opens a transient full-screen expense flow over the current
tab. Opening Activity marks only the server-returned first-page watermark seen after that page is
displayed.

Activity uses a compact monochrome timeline grouped by date. A row shows the applicable actor,
event copy, timestamp, and expense amount/date for expense events. Rows route as follows:

- expense to the immutable read-only expense breakdown;
- pending request to Requests;
- active friendship to Friend Profile;
- unavailable, blocked, deleted, expired, or resolved targets to a disabled safe row.

The expense breakdown displays the saved title, date, total, payer, participants, item shares, fee
shares, discounts, paid amounts, totals, and settlements without recalculation or editing. Owners
and linked registered participants are the only authorized readers.

## 4. Loading and offline behavior

Friends, Requests, Blocked Users, Profile, Activity, and cached expense surfaces use
stale-while-revalidate. A blocking loader is allowed only when no local content exists. Repeat
entry, foreground, pagination, and pull refresh keep cached content visible and use inline
progress. A failed refresh preserves content with an offline or retry banner.

The Activity Room cache is account scoped and stores events, pagination state, exact unread count,
seen cursors, and last successful synchronization. Sign-out and account switching clear the
previous account immediately. Pending seen cursors coalesce and retry when connectivity returns.

## 5. Privacy and exclusions

Block and deletion policy is applied at render time to social actors. Anonymous v1 expenses cannot
appear because they have no authenticated owner. Push notifications, payments, groups, editing
saved expenses, multi-expense settlement, and a separate history browser were out of scope for
this release. Redesign v2 Phase 3 adds payment notes, push notifications and balances
(`docs/REDESIGN_V2_PLAN.md`); editing saved expenses and a separate history browser stay out.

## 6. Rollout

Worker and Android expose Activity only when `ACTIVITY_ENABLED` is on. Backend migrations and
authenticated endpoints deploy before the Android tab is enabled. Disabled Android builds retain
the standalone legacy Add flow and do not expose dead social destinations.
