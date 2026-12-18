import assert from "node:assert/strict";
import { readFile } from "node:fs/promises";
import test from "node:test";
import postgres from "postgres";

const databaseUrl = process.env.TEST_DATABASE_URL;
const acknowledged = process.env.MIGRATION_TEST_ACK === "1";

test("PostgreSQL migrations support empty and previous schemas and are idempotent", {
  skip: !databaseUrl || !acknowledged ? "Set TEST_DATABASE_URL and MIGRATION_TEST_ACK=1" : false,
}, async () => {
  const sql = postgres(databaseUrl!, { max: 1, prepare: false });
  const schemas = [
    `setry_empty_${crypto.randomUUID().replaceAll("-", "")}`,
    `setry_previous_${crypto.randomUUID().replaceAll("-", "")}`,
  ];
  const migrations = await Promise.all([
    "0001_accounts.sql",
    "0002_friends_ready_accounts.sql",
    "0003_social_and_v2_expenses.sql",
    "0004_activity_and_google_avatar_sync.sql",
    "0005_balances_payments_rates.sql",
    "0006_outbox_projection_and_lookups.sql",
    "0007_push_and_reminders.sql",
    "0008_groups.sql",
    "0009_profile_character.sql",
    "0010_email_sign_in_codes.sql",
    "0011_entitlements_and_ai_usage.sql",
    "0012_revenuecat_entitlements.sql",
  ].map((name) => readFile(new URL(`../../postgres-migrations/${name}`, import.meta.url), "utf8")));

  try {
    for (const schema of schemas) {
      await sql.unsafe(`CREATE SCHEMA ${schema}`);
      await sql.unsafe(`SET search_path TO ${schema}, public`);

      if (schema === schemas[1]) {
        await sql.unsafe(migrations[0]);
        const [before] = await sql`
          SELECT is_nullable
          FROM information_schema.columns
          WHERE table_schema = ${schema}
            AND table_name = 'users'
            AND column_name = 'verified_email'
        `;
        assert.equal(before.is_nullable, "NO");

        await sql.unsafe(migrations[1]);
        const [{ id: ownerId }] = await sql`
          INSERT INTO users (firebase_uid, status)
          VALUES ('previous-owner', 'ACTIVE')
          RETURNING id::text
        `;
        await sql`
          INSERT INTO account_expenses (
            owner_user_id, legacy_expense_id, share_id, title, payload,
            guest_passcode_hash, guest_passcode_salt
          ) VALUES (
            ${ownerId}::uuid, 'legacy-expense', 'Legacy123', 'Previous expense',
            ${sql.json({ schemaVersion: 2, currency: "eur", summary: { totalMinor: 1299 } })},
            'hash', 'salt'
          )
        `;
      }

      for (let pass = 0; pass < 2; pass += 1) {
        for (const migration of migrations) await sql.unsafe(migration);
      }

      const [after] = await sql`
        SELECT is_nullable
        FROM information_schema.columns
        WHERE table_schema = ${schema}
          AND table_name = 'users'
          AND column_name = 'verified_email'
      `;
      assert.equal(after.is_nullable, "YES");

      const [profile] = await sql`
        SELECT count(*)::int AS count
        FROM information_schema.columns
        WHERE table_schema = ${schema}
          AND table_name = 'profiles'
          AND column_name IN (
            'username_normalized', 'avatar_object_key',
            'avatar_import_state', 'avatar_import_version'
          )
      `;
      assert.equal(profile.count, 4);

      const [foundationTables] = await sql`
        SELECT count(*)::int AS count
        FROM information_schema.tables
        WHERE table_schema = ${schema}
          AND table_name IN (
            'friend_requests', 'friendships', 'blocked_users', 'friend_invites',
            'friend_usage', 'account_expenses', 'expense_participants'
          )
      `;
      assert.equal(foundationTables.count, 7);

      const [activityTables] = await sql`
        SELECT count(*)::int AS count
        FROM information_schema.tables
        WHERE table_schema = ${schema}
          AND table_name IN (
            'activity_events', 'activity_projection_receipts', 'activity_feed_state'
          )
      `;
      assert.equal(activityTables.count, 3);

      const [avatarSyncColumns] = await sql`
        SELECT count(*)::int AS count
        FROM information_schema.columns
        WHERE table_schema = ${schema}
          AND table_name = 'profiles'
          AND column_name IN (
            'google_avatar_sync_enabled', 'avatar_source', 'avatar_content_hash'
          )
      `;
      assert.equal(avatarSyncColumns.count, 3);

      const [pairLock] = await sql`
        SELECT count(*)::int AS count
        FROM information_schema.routines
        WHERE routine_schema = ${schema}
          AND routine_name = 'setry_lock_social_pair'
      `;
      assert.equal(pairLock.count, 1);

      if (schema === schemas[1]) {
        const [legacyExpense] = await sql`
          SELECT currency, total_minor::text, snapshot_schema_version
          FROM account_expenses
          WHERE legacy_expense_id = 'legacy-expense'
        `;
        assert.deepEqual(legacyExpense, {
          currency: "EUR",
          total_minor: "1299",
          snapshot_schema_version: 2,
        });
        const [backfill] = await sql`
          SELECT count(*)::int AS events,
                 count(*) FILTER (
                   WHERE state.seen_event_id = activity.id
                 )::int AS seen
          FROM activity_events activity
          LEFT JOIN activity_feed_state state
            ON state.user_id = activity.audience_user_id
          WHERE activity.event_type = 'EXPENSE_CREATED'
        `;
        assert.deepEqual(backfill, { events: 1, seen: 1 });
      }
    }
  } finally {
    await sql.unsafe("SET search_path TO public");
    for (const schema of schemas) await sql.unsafe(`DROP SCHEMA IF EXISTS ${schema} CASCADE`);
    await sql.end();
  }
});
