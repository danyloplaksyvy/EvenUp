import assert from "node:assert/strict";
import { readFile } from "node:fs/promises";
import test from "node:test";
import postgres from "postgres";
import { findExpenseByShareId } from "../../src/index.js";
import { handleExpenseRequest, validateAuthenticatedExpense } from "../../src/v2/expense";
import type { VerifiedIdentity, WorkerEnv } from "../../src/v2/types";
import { FakeD1Database, validExpensePayload } from "../../test/fixtures.js";

const databaseUrl = process.env.TEST_DATABASE_URL;
const acknowledged = process.env.MIGRATION_TEST_ACK === "1";
const skipReason = !databaseUrl || !acknowledged
  ? "Set TEST_DATABASE_URL and MIGRATION_TEST_ACK=1"
  : false;
type Database = ReturnType<typeof postgres>;

async function migrations(): Promise<string[]> {
  return Promise.all(["0001_accounts.sql", "0002_friends_ready_accounts.sql", "0003_social_and_v2_expenses.sql", "0004_activity_and_google_avatar_sync.sql", "0005_balances_payments_rates.sql", "0006_outbox_projection_and_lookups.sql", "0007_push_and_reminders.sql", "0008_groups.sql", "0009_profile_character.sql"]
    .map((name) => readFile(new URL(`../../postgres-migrations/${name}`, import.meta.url), "utf8")));
}

async function withExpenseFoundation(
  run: (sql: Database, env: WorkerEnv, users: { owner: string; friend: string; stranger: string }) => Promise<void>,
): Promise<void> {
  const admin = postgres(databaseUrl!, { max: 1, prepare: false });
  const schema = `setry_expense_api_${crypto.randomUUID().replaceAll("-", "")}`;
  const scopedUrl = new URL(databaseUrl!);
  scopedUrl.searchParams.set("options", `-csearch_path=${schema},public`);
  let sql: Database | undefined;
  try {
    await admin.unsafe(`CREATE SCHEMA ${schema}`);
    sql = postgres(scopedUrl.toString(), { max: 4, prepare: false });
    for (const migration of await migrations()) await sql.unsafe(migration);
    const users = {} as { owner: string; friend: string; stranger: string };
    for (const name of ["owner", "friend", "stranger"] as const) {
      const [user] = await sql`
        INSERT INTO users (firebase_uid, status) VALUES (${`firebase-${name}`}, 'ACTIVE')
        RETURNING id::text
      `;
      users[name] = String(user.id);
      await sql`
        INSERT INTO profiles (user_id, username, username_normalized, display_name)
        VALUES (${users[name]}::uuid, ${`expense_${name}`}, ${`expense_${name}`}, ${name})
      `;
    }
    await sql`
      INSERT INTO friendships (user_low_id, user_high_id)
      VALUES (
        LEAST(${users.owner}::uuid, ${users.friend}::uuid),
        GREATEST(${users.owner}::uuid, ${users.friend}::uuid)
      )
    `;
    await run(sql, {
      ACCOUNT_FOUNDATION_ENABLED: "true",
      V2_EXPENSES_ENABLED: "true",
      PUBLIC_WEB_BASE_URL: "https://setry.app",
      HYPERDRIVE: { connectionString: scopedUrl.toString() },
    }, users);
  } finally {
    if (sql) await sql.end();
    await admin.unsafe(`DROP SCHEMA IF EXISTS ${schema} CASCADE`);
    await admin.end();
  }
}

function identity(principal = "firebase-owner"): VerifiedIdentity {
  return {
    principal,
    issuedAt: Math.floor(Date.now() / 1000),
    authenticatedAt: Math.floor(Date.now() / 1000),
    provider: "GOOGLE",
    claimChecks: {
      algorithmAllowed: true,
      keyResolved: true,
      issuerValid: true,
      audienceValid: true,
      subjectPresent: true,
      issuedAtValid: true,
      expiryValid: true,
      emailPresent: false,
      emailVerified: false,
    },
  };
}

function linkedPayload(owner: string, friend: string, friendOverride: Record<string, unknown> = {}) {
  const payload = validExpensePayload({
    participants: [
      {
        id: "participant_1",
        name: "Owner",
        displayNameSnapshot: "Owner",
        linkedUserId: owner,
        source: "SELF",
        creationOrder: 0,
      },
      {
        id: "participant_2",
        name: "Friend",
        displayNameSnapshot: "Friend",
        linkedUserId: friend,
        source: "FRIEND",
        creationOrder: 1,
        ...friendOverride,
      },
    ],
    guestAccess: { passcode: "ABCD" },
  });
  return payload;
}

function saveRequest(payload: unknown, key: string): Request {
  return new Request("https://api.setry.app/v2/expenses", {
    method: "POST",
    headers: {
      "Content-Type": "application/json",
      "Idempotency-Key": key,
    },
    body: JSON.stringify(payload),
  });
}

test("authenticated expense validation rejects unsafe identity and money shapes", () => {
  const owner = "11111111-1111-4111-8111-111111111111";
  const friend = "22222222-2222-4222-8222-222222222222";
  const valid = linkedPayload(owner, friend);
  assert.equal(validateAuthenticatedExpense(valid, owner), null);
  assert.match(
    validateAuthenticatedExpense({ ...valid, receipt: { ...valid.receipt, totalMinor: 12051 } }, owner) ?? "",
    /totals|sum|reconcile/u,
  );
  const guestWithIdentity = linkedPayload(owner, friend, { source: "MANUAL_GUEST" });
  assert.match(validateAuthenticatedExpense(guestWithIdentity, owner) ?? "", /Guest participant/u);
});

test("v2 save persists one PostgreSQL snapshot, updates usage, replays, and remains guest-readable", {
  skip: skipReason,
}, async () => withExpenseFoundation(async (sql, env, users) => {
  const payload = linkedPayload(users.owner, users.friend);
  const response = await handleExpenseRequest(
    saveRequest(payload, "expense-save-valid-0001"),
    env,
    identity(),
    "expense-request-1",
  );
  assert.equal(response.status, 201);
  const body = await response.json() as { expenseId: string; shareId: string; shareUrl: string };
  assert.equal(body.shareUrl, `https://setry.app/e/${body.shareId}`);

  const [stored] = await sql`
    SELECT payload ? 'guestAccess' AS contains_guest_access,
           guest_passcode_hash IS NOT NULL AS has_hash,
           guest_passcode_salt IS NOT NULL AS has_salt,
           (SELECT count(*)::int FROM expense_participants ep WHERE ep.expense_id = account_expenses.id) AS participants
    FROM account_expenses WHERE share_id = ${body.shareId}
  `;
  assert.deepEqual(stored, {
    contains_guest_access: false,
    has_hash: true,
    has_salt: true,
    participants: 2,
  });
  const [usage] = await sql`
    SELECT count(*)::int AS count FROM friend_usage
    WHERE owner_user_id = ${users.owner}::uuid AND friend_user_id = ${users.friend}::uuid
  `;
  assert.equal(usage.count, 1);

  await sql`
    DELETE FROM friendships
    WHERE user_low_id = LEAST(${users.owner}::uuid, ${users.friend}::uuid)
      AND user_high_id = GREATEST(${users.owner}::uuid, ${users.friend}::uuid)
  `;
  const replay = await handleExpenseRequest(
    saveRequest(payload, "expense-save-valid-0001"),
    env,
    identity(),
    "expense-request-replay",
  );
  assert.equal(replay.status, 201);
  assert.deepEqual(await replay.json(), body);
  const [count] = await sql`SELECT count(*)::int AS count FROM account_expenses`;
  assert.equal(count.count, 1);

  const guestRow = await findExpenseByShareId(body.shareId, env);
  assert.equal(guestRow?.id, body.expenseId);
  assert.equal(JSON.parse(guestRow?.payload_json).title, payload.title);
}));

test("v2 save reports only local participant refs for ineligible links", {
  skip: skipReason,
}, async () => withExpenseFoundation(async (_sql, env, users) => {
  const payload = linkedPayload(users.owner, users.stranger);
  const response = await handleExpenseRequest(
    saveRequest(payload, "expense-invalid-link01"),
    env,
    identity(),
    "expense-invalid-link",
  );
  assert.equal(response.status, 409);
  const body = await response.json() as any;
  assert.equal(body.error.code, "LINKED_PARTICIPANT_NOT_ELIGIBLE");
  assert.deepEqual(body.error.details, { participantRefs: ["participant_2"] });
  assert.equal(JSON.stringify(body).includes(users.stranger), false);
}));

test("authenticated detail allows owner and linked participant but hides share credentials", {
  skip: skipReason,
}, async () => withExpenseFoundation(async (_sql, env, users) => {
  const saved = await handleExpenseRequest(
    saveRequest(linkedPayload(users.owner, users.friend), "expense-detail-save-01"),
    env,
    identity("firebase-owner"),
    "expense-detail-save",
  );
  const { expenseId } = await saved.json() as { expenseId: string };
  const request = () => new Request(`https://api.setry.app/v2/expenses/${expenseId}`);

  const owner = await handleExpenseRequest(request(), env, identity("firebase-owner"), "owner-read");
  const participant = await handleExpenseRequest(request(), env, identity("firebase-friend"), "friend-read");
  const stranger = await handleExpenseRequest(request(), env, identity("firebase-stranger"), "stranger-read");

  assert.equal(owner.status, 200);
  assert.equal(participant.status, 200);
  assert.equal(stranger.status, 404);
  const ownerBody = await owner.json() as Record<string, unknown>;
  const participantBody = await participant.json() as Record<string, unknown>;
  assert.equal(ownerBody.role, "OWNER");
  assert.equal(participantBody.role, "PARTICIPANT");
  for (const payload of [ownerBody, participantBody]) {
    const serialized = JSON.stringify(payload).toLowerCase();
    assert.equal(serialized.includes("passcode"), false);
    assert.equal(serialized.includes("shareid"), false);
    assert.equal(serialized.includes("guestaccess"), false);
  }
}));

test("guest lookup falls back to anonymous D1 when PostgreSQL has no matching share", {
  skip: skipReason,
}, async () => withExpenseFoundation(async (_sql, env) => {
  const d1 = new FakeD1Database([{
    id: "anonymous-expense",
    share_id: "D1Share123",
    title: "Anonymous",
    payload_json: JSON.stringify(validExpensePayload()),
    guest_passcode_hash: null,
    guest_passcode_salt: null,
    created_at: "2026-08-02T12:00:00.000Z",
  }]);
  const row = await findExpenseByShareId("D1Share123", { ...env, EXPENSES_DB: d1 });
  assert.equal(row?.id, "anonymous-expense");
}));
