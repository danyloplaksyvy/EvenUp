# PostgreSQL migration runbook

Setry PostgreSQL migrations are forward-only. Apply files in lexical order and
record each successful filename in the environment's migration ledger. Never edit
an already-applied migration to repair a deployed environment.

## Validation

Use a disposable PostgreSQL database whose test role may create and drop schemas:

```bash
cd backend
TEST_DATABASE_URL=postgresql://USER:PASSWORD@127.0.0.1:5432/setry_test \
MIGRATION_TEST_ACK=1 \
npm test
```

The migration tests apply the complete chain twice to both:

- an empty isolated schema;
- a production-like account schema containing a pre-existing authenticated expense.

They also cover canonical relationship constraints, block precedence, request and
invite lifetimes, decline cooldown, pair-lock serialization, one-time invitation
consumption, immutable expense snapshots, linked-friend eligibility, nullable
historical identity, and transactional friend-usage projection.

## Deployment sequence

1. Take a provider snapshot or verified backup.
2. Confirm the Worker version currently deployed is compatible with both the old
   and new schema.
3. Apply pending migrations from one migration job only.
4. Verify tables, constraints, indexes, and triggers before enabling feature flags.
5. Keep `FRIENDS_ENABLED` and `V2_EXPENSES_ENABLED` off until application and
   real-device gates pass.

`0003_social_and_v2_expenses.sql` is intentionally idempotent, but production
orchestration should still record it once rather than using re-execution as normal
deployment behavior.

## Forward-fix procedure

If an applied migration produces an unexpected result:

1. Disable the affected feature flags; do not roll the schema back in place.
2. Capture the failing schema version, PostgreSQL error, and affected constraint or
   index names without exporting user payloads.
3. Add the next numbered migration, such as `0004_<focused_fix>.sql`.
4. Make the fix safe for partially applied states with catalog checks and
   `IF EXISTS`/`IF NOT EXISTS` where PostgreSQL supports them.
5. Add a production-like fixture reproducing the failure and run the full chain
   twice against a disposable database.
6. Apply the forward fix through the same single migration job and verify before
   re-enabling flags.

For destructive data repair or constraint relaxation, require an explicit backup,
reviewed repair query, affected-row estimate, and post-repair verification query.
