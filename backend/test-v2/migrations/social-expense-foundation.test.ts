import assert from "node:assert/strict";
import { readFile } from "node:fs/promises";
import test from "node:test";
import postgres from "postgres";

const databaseUrl = process.env.TEST_DATABASE_URL;
const acknowledged = process.env.MIGRATION_TEST_ACK === "1";
const skipReason = !databaseUrl || !acknowledged
  ? "Set TEST_DATABASE_URL and MIGRATION_TEST_ACK=1"
  : false;

type Database = ReturnType<typeof postgres>;

async function migrationSql(): Promise<string[]> {
  return Promise.all([
    "0001_accounts.sql",
    "0002_friends_ready_accounts.sql",
    "0003_social_and_v2_expenses.sql",
    "0004_activity_and_google_avatar_sync.sql",
    "0005_balances_payments_rates.sql",
    "0006_outbox_projection_and_lookups.sql",
    "0007_push_and_reminders.sql",
    "0008_groups.sql",
    "0009_profile_character.sql",
  ].map((name) => readFile(new URL(`../../postgres-migrations/${name}`, import.meta.url), "utf8")));
}

async function withFoundation(
  prefix: string,
  run: (sql: Database, schema: string) => Promise<void>,
): Promise<void> {
  const sql = postgres(databaseUrl!, { max: 4, prepare: false });
  const schema = `${prefix}_${crypto.randomUUID().replaceAll("-", "")}`;
  try {
    await sql.unsafe(`CREATE SCHEMA ${schema}`);
    await sql.unsafe(`SET search_path TO ${schema}, public`);
    for (const migration of await migrationSql()) await sql.unsafe(migration);
    await run(sql, schema);
  } finally {
    await sql.unsafe("SET search_path TO public");
    await sql.unsafe(`DROP SCHEMA IF EXISTS ${schema} CASCADE`);
    await sql.end();
  }
}

async function createUsers(sql: Database, firebaseUids: string[]): Promise<string[]> {
  const rows = await sql`
    INSERT INTO users ${sql(firebaseUids.map((firebaseUid) => ({
      firebase_uid: firebaseUid,
      status: "ACTIVE",
    })))}
    RETURNING id::text
  `;
  return rows.map((row) => String(row.id));
}

async function canonicalPair(sql: Database, first: string, second: string): Promise<[string, string]> {
  const [row] = await sql`
    SELECT LEAST(${first}::uuid, ${second}::uuid)::text AS low,
           GREATEST(${first}::uuid, ${second}::uuid)::text AS high
  `;
  return [String(row.low), String(row.high)];
}

test("social constraints enforce canonical pairs, request lifecycle, and block precedence", {
  skip: skipReason,
}, async () => {
  await withFoundation("setry_social", async (sql) => {
    const [alice, bob, charlie] = await createUsers(sql, ["alice", "bob", "charlie"]);
    const [low, high] = await canonicalPair(sql, alice, bob);

    const [{ id: requestId }] = await sql`
      INSERT INTO friend_requests (requester_id, recipient_id)
      VALUES (${alice}::uuid, ${bob}::uuid)
      RETURNING id::text
    `;
    const [pending] = await sql`
      SELECT expires_at - created_at AS lifetime
      FROM friend_requests
      WHERE id = ${requestId}::uuid
    `;
    assert.equal(String(pending.lifetime), "30 days");

    await assert.rejects(
      sql`
        INSERT INTO friend_requests (requester_id, recipient_id)
        VALUES (${bob}::uuid, ${alice}::uuid)
      `,
      (error: { code?: string }) => error.code === "23505",
    );

    await sql`
      UPDATE friend_requests SET status = 'DECLINED'
      WHERE id = ${requestId}::uuid
    `;
    const [declined] = await sql`
      SELECT declined_cooldown_until - resolved_at AS cooldown
      FROM friend_requests
      WHERE id = ${requestId}::uuid
    `;
    assert.equal(String(declined.cooldown), "14 days");

    const [{ id: acceptedRequestId }] = await sql`
      INSERT INTO friend_requests (requester_id, recipient_id)
      VALUES (${bob}::uuid, ${alice}::uuid)
      RETURNING id::text
    `;
    await sql`
      UPDATE friend_requests SET status = 'ACCEPTED'
      WHERE id = ${acceptedRequestId}::uuid
    `;
    await sql`
      INSERT INTO friendships (user_low_id, user_high_id, created_by_request_id)
      VALUES (${low}::uuid, ${high}::uuid, ${acceptedRequestId}::uuid)
    `;

    await assert.rejects(
      sql`
        INSERT INTO friend_requests (requester_id, recipient_id)
        VALUES (${alice}::uuid, ${bob}::uuid)
      `,
      (error: { code?: string }) => error.code === "23514",
    );

    await assert.rejects(
      sql`
        INSERT INTO friendships (user_low_id, user_high_id)
        VALUES (${high}::uuid, ${low}::uuid)
      `,
      (error: { code?: string }) => error.code === "23514",
    );

    await sql`
      INSERT INTO blocked_users (blocker_id, blocked_id)
      VALUES (${alice}::uuid, ${bob}::uuid)
    `;
    const [friendshipAfterBlock] = await sql`
      SELECT count(*)::int AS count FROM friendships
      WHERE user_low_id = ${low}::uuid AND user_high_id = ${high}::uuid
    `;
    assert.equal(friendshipAfterBlock.count, 0);

    await assert.rejects(
      sql`
        INSERT INTO friendships (user_low_id, user_high_id)
        VALUES (${low}::uuid, ${high}::uuid)
      `,
      (error: { code?: string }) => error.code === "23514",
    );

    const [{ id: pendingForBlock }] = await sql`
      INSERT INTO friend_requests (requester_id, recipient_id)
      VALUES (${alice}::uuid, ${charlie}::uuid)
      RETURNING id::text
    `;
    await sql`
      INSERT INTO blocked_users (blocker_id, blocked_id)
      VALUES (${charlie}::uuid, ${alice}::uuid)
    `;
    const [cancelled] = await sql`
      SELECT status, resolved_at IS NOT NULL AS resolved
      FROM friend_requests WHERE id = ${pendingForBlock}::uuid
    `;
    assert.deepEqual(cancelled, { status: "CANCELLED", resolved: true });

    const tokenHash = crypto.getRandomValues(new Uint8Array(32));
    const [invite] = await sql`
      INSERT INTO friend_invites (inviter_id, token_hash)
      VALUES (${alice}::uuid, ${tokenHash})
      RETURNING expires_at - created_at AS lifetime
    `;
    assert.equal(String(invite.lifetime), "30 days");
    const [rawTokenColumn] = await sql`
      SELECT count(*)::int AS count
      FROM information_schema.columns
      WHERE table_schema = current_schema()
        AND table_name = 'friend_invites'
        AND column_name IN ('token', 'raw_token')
    `;
    assert.equal(rawTokenColumn.count, 0);

    await sql`
      INSERT INTO idempotency_records (
        user_id, operation, idempotency_key, request_hash,
        record_state, response_status, response_json, expires_at
      ) VALUES (
        ${alice}::uuid, 'friend-request:create', 'idempotency-key', 'request-hash',
        'IN_PROGRESS', NULL, NULL, now() + interval '24 hours'
      )
    `;
    await assert.rejects(
      sql`
        INSERT INTO idempotency_records (
          user_id, operation, idempotency_key, request_hash,
          record_state, response_status, response_json, expires_at
        ) VALUES (
          ${alice}::uuid, 'friend-request:create', 'invalid-completed', 'request-hash',
          'COMPLETED', NULL, NULL, now() + interval '24 hours'
        )
      `,
      (error: { code?: string }) => error.code === "23514",
    );

    await sql`
      INSERT INTO outbox_events (
        aggregate_type, aggregate_id, actor_user_id, event_type, payload, dedupe_key
      ) VALUES (
        'FRIEND_REQUEST', ${pendingForBlock}::uuid, ${alice}::uuid,
        'friend_request_cancelled', '{}'::jsonb, 'social-event-key'
      )
    `;
    await assert.rejects(
      sql`
        INSERT INTO outbox_events (
          aggregate_type, aggregate_id, actor_user_id, event_type, payload, dedupe_key
        ) VALUES (
          'FRIEND_REQUEST', ${pendingForBlock}::uuid, ${alice}::uuid,
          'friend_request_cancelled', '{}'::jsonb, 'social-event-key'
        )
      `,
      (error: { code?: string }) => error.code === "23505",
    );
  });
});

test("v2 expenses preserve immutable snapshots and nullable historical friend identity", {
  skip: skipReason,
}, async () => {
  await withFoundation("setry_expense", async (sql) => {
    const [owner, friend, nonFriend] = await createUsers(sql, [
      "expense-owner",
      "expense-friend",
      "expense-non-friend",
    ]);
    const [friendLow, friendHigh] = await canonicalPair(sql, owner, friend);
    await sql`
      INSERT INTO friendships (user_low_id, user_high_id)
      VALUES (${friendLow}::uuid, ${friendHigh}::uuid)
    `;
    const snapshot = {
      schemaVersion: 2,
      currency: "USD",
      summary: { totalMinor: 2500 },
      participants: [],
    };
    const [{ id: expenseId }] = await sql`
      INSERT INTO account_expenses (
        owner_user_id, legacy_expense_id, share_id, title, payload,
        guest_passcode_hash, guest_passcode_salt, currency, total_minor,
        snapshot_schema_version
      ) VALUES (
        ${owner}::uuid, 'expense-local-ref', 'Share123', 'Dinner', ${sql.json(snapshot)},
        'passcode-hash', 'passcode-salt', 'USD', 2500, 2
      )
      RETURNING id::text
    `;

    await sql.begin(async (tx) => {
      await tx`
        INSERT INTO expense_participants (
          expense_id, participant_ref, linked_user_id, display_name_snapshot,
          source, creation_order, paid_minor
        ) VALUES
          (${expenseId}::uuid, 'participant-self', ${owner}::uuid, 'Owner', 'SELF', 0, 2500),
          (${expenseId}::uuid, 'participant-friend', ${friend}::uuid, 'Friend', 'FRIEND', 1, 0)
      `;
    });

    const [usage] = await sql`
      SELECT count(*)::int AS count
      FROM friend_usage
      WHERE owner_user_id = ${owner}::uuid AND friend_user_id = ${friend}::uuid
    `;
    assert.equal(usage.count, 1);

    await assert.rejects(
      sql`
        UPDATE account_expenses SET payload = ${sql.json({ ...snapshot, title: "Changed" })}
        WHERE id = ${expenseId}::uuid
      `,
      (error: { code?: string }) => error.code === "23514",
    );

    await assert.rejects(
      sql`
        UPDATE expense_participants SET display_name_snapshot = 'Renamed'
        WHERE expense_id = ${expenseId}::uuid AND participant_ref = 'participant-friend'
      `,
      (error: { code?: string }) => error.code === "23514",
    );

    await assert.rejects(
      sql`
        INSERT INTO expense_participants (
          expense_id, participant_ref, linked_user_id, display_name_snapshot,
          source, creation_order
        ) VALUES (
          ${expenseId}::uuid, 'invalid-friend', ${nonFriend}::uuid, 'Not a friend',
          'FRIEND', 2
        )
      `,
      (error: { code?: string }) => error.code === "23514",
    );

    await assert.rejects(
      sql`
        INSERT INTO expense_participants (
          expense_id, participant_ref, linked_user_id, display_name_snapshot,
          source, creation_order
        ) VALUES (
          ${expenseId}::uuid, 'invalid-guest', ${friend}::uuid, 'Friend',
          'REGISTERED_GUEST', 2
        )
      `,
      (error: { code?: string }) => error.code === "23514",
    );

    await sql`DELETE FROM users WHERE id = ${friend}::uuid`;
    const [historicalFriend] = await sql`
      SELECT linked_user_id, display_name_snapshot, source
      FROM expense_participants
      WHERE expense_id = ${expenseId}::uuid AND participant_ref = 'participant-friend'
    `;
    assert.deepEqual(historicalFriend, {
      linked_user_id: null,
      display_name_snapshot: "Friend",
      source: "FRIEND",
    });

    await sql`
      UPDATE account_expenses SET state = 'DELETED', deleted_at = now(), updated_at = now()
      WHERE id = ${expenseId}::uuid
    `;
  });
});

test("pair locks serialize races and invite consumption has one winner", {
  skip: skipReason,
}, async () => {
  await withFoundation("setry_race", async (sql, schema) => {
    const [inviter, recipientOne, recipientTwo] = await createUsers(sql, [
      "invite-owner",
      "invite-recipient-one",
      "invite-recipient-two",
    ]);

    const clientOne = postgres(databaseUrl!, { max: 1, prepare: false });
    const clientTwo = postgres(databaseUrl!, { max: 1, prepare: false });
    try {
      let releaseFirstLock!: () => void;
      let reportFirstLock!: () => void;
      const firstLockAcquired = new Promise<void>((resolve) => { reportFirstLock = resolve; });
      const holdFirstLock = new Promise<void>((resolve) => { releaseFirstLock = resolve; });

      const firstTransaction = clientOne.begin(async (tx) => {
        await tx.unsafe(`SET search_path TO ${schema}, public`);
        await tx`SELECT setry_lock_social_pair(${inviter}::uuid, ${recipientOne}::uuid)`;
        reportFirstLock();
        await holdFirstLock;
      });
      await firstLockAcquired;

      await assert.rejects(
        clientTwo.begin(async (tx) => {
          await tx.unsafe(`SET search_path TO ${schema}, public`);
          await tx.unsafe("SET LOCAL lock_timeout = '100ms'");
          await tx`SELECT setry_lock_social_pair(${recipientOne}::uuid, ${inviter}::uuid)`;
        }),
        (error: { code?: string }) => error.code === "55P03",
      );
      releaseFirstLock();
      await firstTransaction;

      await clientOne.unsafe(`SET search_path TO ${schema}, public`);
      await clientTwo.unsafe(`SET search_path TO ${schema}, public`);
      const tokenHash = crypto.getRandomValues(new Uint8Array(32));
      const [{ id: inviteId }] = await clientOne`
        INSERT INTO friend_invites (inviter_id, token_hash)
        VALUES (${inviter}::uuid, ${tokenHash})
        RETURNING id::text
      `;

      const consume = (client: Database, recipient: string) => client`
        UPDATE friend_invites
        SET state = 'ACCEPTED', consumed_at = now(), accepted_by_user_id = ${recipient}::uuid
        WHERE id = ${inviteId}::uuid AND state = 'ACTIVE' AND expires_at > now()
        RETURNING id::text
      `;
      const results = await Promise.all([
        consume(clientOne, recipientOne),
        consume(clientTwo, recipientTwo),
      ]);
      assert.deepEqual(results.map((rows) => rows.length).sort(), [0, 1]);
    } finally {
      await clientOne.end();
      await clientTwo.end();
    }
  });
});
