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

const BEFORE_0005 = [
  "0001_accounts.sql",
  "0002_friends_ready_accounts.sql",
  "0003_social_and_v2_expenses.sql",
  "0004_activity_and_google_avatar_sync.sql",
];

async function migration(name: string): Promise<string> {
  return readFile(new URL(`../../postgres-migrations/${name}`, import.meta.url), "utf8");
}

async function withSchema(run: (sql: Database) => Promise<void>): Promise<void> {
  const sql = postgres(databaseUrl!, { max: 1, prepare: false });
  const schema = `balances_${crypto.randomUUID().replaceAll("-", "")}`;
  try {
    await sql.unsafe(`CREATE SCHEMA ${schema}`);
    await sql.unsafe(`SET search_path TO ${schema}, public`);
    for (const name of BEFORE_0005) await sql.unsafe(await migration(name));
    await run(sql);
  } finally {
    await sql.unsafe("SET search_path TO public");
    await sql.unsafe(`DROP SCHEMA IF EXISTS ${schema} CASCADE`);
    await sql.end();
  }
}

async function friends(sql: Database): Promise<[string, string]> {
  const rows = await sql`
    INSERT INTO users ${sql([{ firebase_uid: "owner", status: "ACTIVE" }, { firebase_uid: "friend", status: "ACTIVE" }])}
    RETURNING id::text
  `;
  const [owner, friend] = rows.map((row) => String(row.id));
  await sql`
    INSERT INTO friendships (user_low_id, user_high_id)
    VALUES (LEAST(${owner}::uuid, ${friend}::uuid), GREATEST(${owner}::uuid, ${friend}::uuid))
  `;
  return [owner, friend];
}

async function savedExpense(sql: Database, owner: string, friend: string): Promise<string> {
  const payload = {
    summary: {
      participantSummaries: [
        { participantId: "p-self", shareMinor: 1500, paidMinor: 2500, netBalanceMinor: 1000 },
        { participantId: "p-friend", shareMinor: 1000, paidMinor: 0, netBalanceMinor: -1000 },
      ],
    },
  };
  const [{ id }] = await sql`
    INSERT INTO account_expenses (
      owner_user_id, legacy_expense_id, share_id, title, payload,
      guest_passcode_hash, guest_passcode_salt, currency, total_minor, snapshot_schema_version
    ) VALUES (
      ${owner}::uuid, 'legacy-1', 'Share0005', 'Dinner', ${sql.json(payload)},
      'hash', 'salt', 'EUR', 2500, 1
    )
    RETURNING id::text
  `;
  await sql`
    INSERT INTO expense_participants (
      expense_id, participant_ref, linked_user_id, display_name_snapshot, source, creation_order, paid_minor
    ) VALUES
      (${id}::uuid, 'p-self', ${owner}::uuid, 'Owner', 'SELF', 0, 2500),
      (${id}::uuid, 'p-friend', ${friend}::uuid, 'Friend', 'FRIEND', 1, 0)
  `;
  return String(id);
}

test("0005 backfills shares from saved summaries and is safe to apply twice", {
  skip: skipReason,
}, async () => withSchema(async (sql) => {
  const [owner, friend] = await friends(sql);
  const expenseId = await savedExpense(sql, owner, friend);

  const migration0005 = await migration("0005_balances_payments_rates.sql");
  await sql.unsafe(migration0005);
  await sql.unsafe(migration0005);

  const shares = await sql`
    SELECT participant_ref, share_minor FROM expense_participants
    WHERE expense_id = ${expenseId}::uuid ORDER BY creation_order
  `;
  assert.deepEqual(shares.map((row) => [row.participant_ref, Number(row.share_minor)]), [["p-self", 1500], ["p-friend", 1000]]);

  // Shares are set once; afterwards participants stay immutable.
  await assert.rejects(
    sql`UPDATE expense_participants SET share_minor = 1 WHERE expense_id = ${expenseId}::uuid`,
    (error: { code?: string }) => error.code === "23514",
  );
  await assert.rejects(
    sql`UPDATE expense_participants SET display_name_snapshot = 'Renamed' WHERE expense_id = ${expenseId}::uuid`,
    (error: { code?: string }) => error.code === "23514",
  );
}));

test("payments allow only recorded to confirmed, undone, or not received, and stay immutable", {
  skip: skipReason,
}, async () => withSchema(async (sql) => {
  await sql.unsafe(await migration("0005_balances_payments_rates.sql"));
  const [owner, friend] = await friends(sql);

  const [{ id }] = await sql`
    INSERT INTO payments (from_user_id, to_user_id, recorded_by_user_id, amount_minor, currency, method)
    VALUES (${friend}::uuid, ${owner}::uuid, ${friend}::uuid, 1000, 'EUR', 'CASH')
    RETURNING id::text
  `;

  await assert.rejects(
    sql`UPDATE payments SET amount_minor = 2000 WHERE id = ${id}::uuid`,
    (error: { code?: string }) => error.code === "23514",
  );

  const [undone] = await sql`UPDATE payments SET status = 'UNDONE' WHERE id = ${id}::uuid RETURNING status, resolved_at`;
  assert.equal(undone.status, "UNDONE");
  assert.notEqual(undone.resolved_at, null);

  await assert.rejects(
    sql`UPDATE payments SET status = 'CONFIRMED' WHERE id = ${id}::uuid`,
    (error: { code?: string }) => error.code === "23514",
  );

  // A stranger cannot be the recorder, and nobody can pay themselves.
  await assert.rejects(
    sql`
      INSERT INTO payments (from_user_id, to_user_id, recorded_by_user_id, amount_minor, currency, method)
      VALUES (${owner}::uuid, ${owner}::uuid, ${owner}::uuid, 100, 'EUR', 'CASH')
    `,
    (error: { code?: string }) => error.code === "23514",
  );
  await assert.rejects(
    sql`
      INSERT INTO payments (from_user_id, to_user_id, recorded_by_user_id, amount_minor, currency, method)
      VALUES (${owner}::uuid, ${friend}::uuid, ${owner}::uuid, 0, 'EUR', 'CASH')
    `,
    (error: { code?: string }) => error.code === "23514",
  );
}));

test("activity accepts payment and reminder notes, and rates and discovery enforce their shapes", {
  skip: skipReason,
}, async () => withSchema(async (sql) => {
  await sql.unsafe(await migration("0005_balances_payments_rates.sql"));
  const [owner, friend] = await friends(sql);

  for (const eventType of ["PAYMENT_RECORDED", "PAYMENT_CONFIRMED", "PAYMENT_UNDONE", "PAYMENT_NOT_RECEIVED", "REMINDER_RECEIVED"]) {
    await sql`
      INSERT INTO activity_events (dedupe_key, audience_user_id, actor_user_id, event_type, aggregate_id, occurred_at)
      VALUES (${eventType}, ${owner}::uuid, ${friend}::uuid, ${eventType}, gen_random_uuid(), now())
    `;
  }
  await assert.rejects(
    sql`
      INSERT INTO activity_events (dedupe_key, audience_user_id, event_type, aggregate_id, occurred_at)
      VALUES ('bad', ${owner}::uuid, 'SOMETHING_ELSE', gen_random_uuid(), now())
    `,
    (error: { code?: string }) => error.code === "23514",
  );

  await sql`
    INSERT INTO exchange_rates (base_currency, quote_currency, rate_date, rate_scaled, source)
    VALUES ('USD', 'UAH', '2026-12-15', 41250000000, 'openexchangerates')
  `;
  await assert.rejects(
    sql`
      INSERT INTO exchange_rates (base_currency, quote_currency, rate_date, rate_scaled, source)
      VALUES ('USD', 'EUR', '2026-12-15', 0, 'openexchangerates')
    `,
    (error: { code?: string }) => error.code === "23514",
  );

  await assert.rejects(
    sql`INSERT INTO contact_discovery (user_id, email_digest) VALUES (${owner}::uuid, 'person@example.com')`,
    (error: { code?: string }) => error.code === "23514",
  );
}));
