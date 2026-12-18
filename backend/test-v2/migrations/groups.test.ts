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

const CHAIN = [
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
];

const rejected = (error: { code?: string }) => error.code === "23514";

async function migration(name: string): Promise<string> {
  return readFile(new URL(`../../postgres-migrations/${name}`, import.meta.url), "utf8");
}

async function withSchema(run: (sql: Database) => Promise<void>): Promise<void> {
  const sql = postgres(databaseUrl!, { max: 1, prepare: false, onnotice: () => {} });
  const schema = `groups_${crypto.randomUUID().replaceAll("-", "")}`;
  try {
    await sql.unsafe(`CREATE SCHEMA ${schema}`);
    await sql.unsafe(`SET search_path TO ${schema}, public`);
    for (const name of CHAIN) await sql.unsafe(await migration(name));
    // Safe to apply twice.
    await sql.unsafe(await migration("0008_groups.sql"));
    await run(sql);
  } finally {
    await sql.unsafe("SET search_path TO public");
    await sql.unsafe(`DROP SCHEMA IF EXISTS ${schema} CASCADE`);
    await sql.end();
  }
}

async function users(sql: Database, ...names: string[]): Promise<string[]> {
  const rows = await sql`
    INSERT INTO users ${sql(names.map((name) => ({ firebase_uid: name, status: "ACTIVE" })))}
    RETURNING id::text
  `;
  return rows.map((row) => String(row.id));
}

async function befriend(sql: Database, a: string, b: string): Promise<void> {
  await sql`
    INSERT INTO friendships (user_low_id, user_high_id)
    VALUES (LEAST(${a}::uuid, ${b}::uuid), GREATEST(${a}::uuid, ${b}::uuid))
  `;
}

async function newGroup(sql: Database, creator: string): Promise<string> {
  const [{ id }] = await sql`
    INSERT INTO groups (name, kind, created_by_user_id) VALUES ('Trip to Paris', 'TRIP', ${creator}::uuid)
    RETURNING id::text
  `;
  await sql`
    INSERT INTO group_members (group_id, user_id, added_by_user_id)
    VALUES (${id}::uuid, ${creator}::uuid, ${creator}::uuid)
  `;
  return String(id);
}

async function addMember(sql: Database, group: string, user: string, by: string) {
  return sql`
    INSERT INTO group_members (group_id, user_id, added_by_user_id)
    VALUES (${group}::uuid, ${user}::uuid, ${by}::uuid)
  `;
}

async function groupExpense(sql: Database, owner: string, group: string | null, ref: string): Promise<string> {
  const [{ id }] = await sql`
    INSERT INTO account_expenses (
      owner_user_id, legacy_expense_id, share_id, title, payload,
      guest_passcode_hash, guest_passcode_salt, currency, total_minor, snapshot_schema_version, group_id
    ) VALUES (
      ${owner}::uuid, ${ref}, ${ref}, 'Groceries', ${sql.json({})},
      'hash', 'salt', 'EUR', 3000, 1, ${group}::uuid
    )
    RETURNING id::text
  `;
  return String(id);
}

test("groups validate their name and kind", { skip: skipReason }, async () => withSchema(async (sql) => {
  const [creator] = await users(sql, "creator");
  await assert.rejects(
    sql`INSERT INTO groups (name, kind, created_by_user_id) VALUES ('  ', 'TRIP', ${creator}::uuid)`,
    rejected,
  );
  await assert.rejects(
    sql`INSERT INTO groups (name, kind, created_by_user_id) VALUES ('Trip', 'HOLIDAY', ${creator}::uuid)`,
    rejected,
  );
  await assert.rejects(
    sql`INSERT INTO groups (name, kind, state) VALUES ('Trip', 'TRIP', 'DELETED')`,
    rejected,
  );
}));

test("the creator joins first, then members add only their own friends", {
  skip: skipReason,
}, async () => withSchema(async (sql) => {
  const [creator, friend, friendOfFriend, stranger] = await users(sql, "creator", "friend", "fof", "stranger");
  await befriend(sql, creator, friend);
  await befriend(sql, friend, friendOfFriend);

  const group = await newGroup(sql, creator);
  // Nobody else adds themselves, and the creator cannot add themselves twice.
  await assert.rejects(addMember(sql, group, stranger, stranger), rejected);

  await addMember(sql, group, friend, creator);
  // The creator is not friends with this person; the friend who is a member is.
  await assert.rejects(addMember(sql, group, friendOfFriend, creator), rejected);
  await addMember(sql, group, friendOfFriend, friend);
  // A stranger is nobody's friend; a non-member cannot add people.
  await assert.rejects(addMember(sql, group, stranger, creator), rejected);

  // A block between adder and added stops it.
  const [blocked] = await users(sql, "blocked");
  await befriend(sql, creator, blocked);
  await sql`INSERT INTO blocked_users (blocker_id, blocked_id) VALUES (${blocked}::uuid, ${creator}::uuid)`;
  await assert.rejects(addMember(sql, group, blocked, creator), rejected);

  const [{ count }] = await sql`
    SELECT count(*)::int AS count FROM group_members WHERE group_id = ${group}::uuid AND left_at IS NULL
  `;
  assert.equal(count, 3);
}));

test("leaving keeps the row, and only a member who is a friend adds someone back", {
  skip: skipReason,
}, async () => withSchema(async (sql) => {
  const [creator, friend] = await users(sql, "creator", "friend");
  await befriend(sql, creator, friend);
  const group = await newGroup(sql, creator);
  await addMember(sql, group, friend, creator);

  await sql`UPDATE group_members SET left_at = now() WHERE group_id = ${group}::uuid AND user_id = ${friend}::uuid`;
  // Rejoining on their own is refused; being added back by a member friend works.
  await assert.rejects(
    sql`
      UPDATE group_members SET left_at = NULL, added_by_user_id = ${friend}::uuid
      WHERE group_id = ${group}::uuid AND user_id = ${friend}::uuid
    `,
    rejected,
  );
  await sql`
    UPDATE group_members SET left_at = NULL, added_by_user_id = ${creator}::uuid
    WHERE group_id = ${group}::uuid AND user_id = ${friend}::uuid
  `;

  // Nobody joins a deleted group.
  await sql`UPDATE group_members SET left_at = now() WHERE group_id = ${group}::uuid`;
  await sql`UPDATE groups SET state = 'DELETED', deleted_at = now() WHERE id = ${group}::uuid`;
  await assert.rejects(
    sql`
      UPDATE group_members SET left_at = NULL, added_by_user_id = ${creator}::uuid
      WHERE group_id = ${group}::uuid AND user_id = ${friend}::uuid
    `,
    rejected,
  );
}));

test("group expenses link members who are not friends, and their group is immutable", {
  skip: skipReason,
}, async () => withSchema(async (sql) => {
  const [creator, friend, friendOfFriend, outsider] = await users(sql, "creator", "friend", "fof", "outsider");
  await befriend(sql, creator, friend);
  await befriend(sql, friend, friendOfFriend);
  await befriend(sql, creator, outsider);
  const group = await newGroup(sql, creator);
  await addMember(sql, group, friend, creator);
  await addMember(sql, group, friendOfFriend, friend);

  // Only a member adds an expense to the group.
  await assert.rejects(groupExpense(sql, outsider, group, "out-1"), rejected);

  const expense = await groupExpense(sql, creator, group, "grp-1");
  await sql`
    INSERT INTO expense_participants (
      expense_id, participant_ref, linked_user_id, display_name_snapshot, source, creation_order, paid_minor
    ) VALUES
      (${expense}::uuid, 'p-self', ${creator}::uuid, 'Creator', 'SELF', 0, 3000),
      (${expense}::uuid, 'p-friend', ${friend}::uuid, 'Friend', 'FRIEND', 1, 0),
      (${expense}::uuid, 'p-member', ${friendOfFriend}::uuid, 'Member', 'GROUP_MEMBER', 2, 0)
  `;

  // A friend who is not in the group cannot be a GROUP_MEMBER participant.
  await assert.rejects(
    sql`
      INSERT INTO expense_participants (expense_id, participant_ref, linked_user_id, display_name_snapshot, source, creation_order)
      VALUES (${expense}::uuid, 'p-out', ${outsider}::uuid, 'Outsider', 'GROUP_MEMBER', 3)
    `,
    rejected,
  );
  // Outside a group, GROUP_MEMBER is never allowed.
  const plain = await groupExpense(sql, friendOfFriend, null, "plain-1");
  await assert.rejects(
    sql`
      INSERT INTO expense_participants (expense_id, participant_ref, linked_user_id, display_name_snapshot, source, creation_order)
      VALUES (${plain}::uuid, 'p-x', ${creator}::uuid, 'Creator', 'GROUP_MEMBER', 1)
    `,
    rejected,
  );
  // A guest still has no link.
  await assert.rejects(
    sql`
      INSERT INTO expense_participants (expense_id, participant_ref, linked_user_id, display_name_snapshot, source, creation_order)
      VALUES (${expense}::uuid, 'p-guest', ${outsider}::uuid, 'Guest', 'MANUAL_GUEST', 4)
    `,
    rejected,
  );

  await assert.rejects(sql`UPDATE account_expenses SET group_id = NULL WHERE id = ${expense}::uuid`, rejected);
}));

test("group payments need both people in the group, and their group is immutable", {
  skip: skipReason,
}, async () => withSchema(async (sql) => {
  const [creator, friend, outsider] = await users(sql, "creator", "friend", "outsider");
  await befriend(sql, creator, friend);
  await befriend(sql, creator, outsider);
  const group = await newGroup(sql, creator);
  await addMember(sql, group, friend, creator);

  await assert.rejects(
    sql`
      INSERT INTO payments (from_user_id, to_user_id, recorded_by_user_id, amount_minor, currency, method, group_id)
      VALUES (${outsider}::uuid, ${creator}::uuid, ${outsider}::uuid, 500, 'EUR', 'CASH', ${group}::uuid)
    `,
    rejected,
  );
  const [{ id }] = await sql`
    INSERT INTO payments (from_user_id, to_user_id, recorded_by_user_id, amount_minor, currency, method, group_id)
    VALUES (${friend}::uuid, ${creator}::uuid, ${friend}::uuid, 500, 'EUR', 'CASH', ${group}::uuid)
    RETURNING id::text
  `;
  await assert.rejects(sql`UPDATE payments SET group_id = NULL WHERE id = ${id}::uuid`, rejected);
  const [confirmed] = await sql`UPDATE payments SET status = 'CONFIRMED' WHERE id = ${id}::uuid RETURNING status`;
  assert.equal(confirmed.status, "CONFIRMED");
}));

test("activity accepts the added-to-a-group note", { skip: skipReason }, async () => withSchema(async (sql) => {
  const [user] = await users(sql, "user");
  await sql`
    INSERT INTO activity_events (dedupe_key, audience_user_id, event_type, aggregate_id, occurred_at)
    VALUES ('group-added-1', ${user}::uuid, 'GROUP_MEMBER_ADDED', gen_random_uuid(), now())
  `;
  await sql`
    INSERT INTO activity_events (dedupe_key, audience_user_id, event_type, aggregate_id, occurred_at)
    VALUES ('reminder-1', ${user}::uuid, 'REMINDER_RECEIVED', gen_random_uuid(), now())
  `;
}));
