# Activity, navigation, loading, and profile-photo implementation

**Status:** Accepted

## Delivery tasks

1. Stabilize account and collection refreshes with single-flight stale-while-revalidate behavior.
2. Ship the `Friends · Add · Activity` shell and feature-owned guarded expense-flow close.
3. Add durable Activity projection, cursor/seen APIs, authenticated expense reads, and backfill.
4. Add account-scoped Android Activity caching, timeline UI, badges, routing, and saved detail.
5. Synchronize the verified Google photo server-side into the private Split Pay R2 avatar copy.

## Required implementation boundaries

- `TopLevelDestination` contains only `FRIENDS` and `ACTIVITY`.
- Friends and Activity have separately decorated Navigation 3 stacks. Expense creation has a fresh
  transient stack that records its origin and hides the bottom bar for its complete lifetime.
- Every expense screen exposes Close. Empty flows close immediately; meaningful input asks to
  discard. Confirmation clears draft, AI session, pending authentication action, pending friend
  selection, and the transient stack.
- Activity uses domain, data, and feature API/implementation modules. Network and Room models do
  not escape the data implementation.
- `ActivityRepository` exposes cached feed/count observation, refresh, pagination, and mark-seen.
- `ExpenseRepository.getExpense` returns an immutable `SavedExpense` snapshot without recalculation.
- Projected events are deduplicated, retryable, account scoped, privacy filtered, and never part of
  the success condition of the originating mutation.
- Google photo sync accepts only a verified server-side claim, validates HTTPS host, MIME, size,
  and signature, and stores no raw URL. Remove opts out; Use Google photo opts back in.

## Validation

- Navigation tests cover default tab, retained stacks, expense overlay origin restoration, root
  Back behavior, bottom-bar visibility, badge semantics, and Add button semantics.
- Loading tests prove cached content is not replaced by a blocking spinner on repeat refresh.
- Activity tests cover isolation, offline cache, pagination, unread/seen races, routing, privacy,
  projection deduplication, and owner/participant expense authorization.
- Photo tests cover initial sync, replacement, identical-content no-op, opt-out/re-enable, recovery,
  and absence of raw Google URLs from persistence and logs.
- Run targeted Gradle tests, Worker tests/type checks, `assembleDevDebug`, connected Compose tests
  when a device is present, and PostgreSQL migration tests when the acknowledged test database is
  configured.
