import assert from "node:assert/strict";
import { readFile } from "node:fs/promises";
import test from "node:test";
import postgres from "postgres";
import { handleAccountRequest } from "../../src/v2/account";
import { handleActivityRequest, projectActivityEvents } from "../../src/v2/activity";
import { handleBalancesRequest } from "../../src/v2/balances";
import { handleExpenseRequest } from "../../src/v2/expense";
import { balancesFor, expenseInvolvement, handleGroupsRequest, netGroupDebts } from "../../src/v2/groups";
import type { VerifiedIdentity, WorkerEnv } from "../../src/v2/types";
import { validExpensePayload } from "../../test/fixtures.js";

const databaseUrl = process.env.TEST_DATABASE_URL;
const acknowledged = process.env.MIGRATION_TEST_ACK === "1";
const skipReason = !databaseUrl || !acknowledged
  ? "Set TEST_DATABASE_URL and MIGRATION_TEST_ACK=1"
  : false;
type Database = ReturnType<typeof postgres>;

// --- Pure group balance rules ------------------------------------------------------------------

const debt = (debtorId: string, creditorId: string, amountMinor: bigint, currency = "EUR") =>
  ({ debtorId, creditorId, currency, amountMinor });

test("group debts net per pair and currency and are never simplified across people", () => {
  const netted = netGroupDebts([
    debt("ann", "bob", 3000n),
    debt("bob", "ann", 1000n),
    // Bob owes Cat and Cat owes Ann: still two debts, not "Bob owes Ann".
    debt("bob", "cat", 500n),
    debt("cat", "ann", 500n),
    debt("ann", "bob", 700n, "USD"),
    // Cancels out completely.
    debt("dan", "eve", 200n),
    debt("eve", "dan", 200n),
  ]);
  assert.deepEqual(netted, [
    debt("ann", "bob", 2000n),
    debt("bob", "cat", 500n),
    debt("cat", "ann", 500n),
    debt("ann", "bob", 700n, "USD"),
  ]);
});

test("a payment reverses a debt and overpaying flips its direction", () => {
  // Bob owes Ann 30.00; Bob pays Ann 30.00 (recorded as Ann owing Bob 30.00) → settled.
  assert.deepEqual(netGroupDebts([debt("bob", "ann", 3000n), debt("ann", "bob", 3000n)]), []);
  assert.deepEqual(netGroupDebts([debt("bob", "ann", 3000n), debt("ann", "bob", 3100n)]), [debt("ann", "bob", 100n)]);
});

test("a member's balances are positive when others owe them", () => {
  const debts = netGroupDebts([debt("bob", "ann", 2500n), debt("ann", "cat", 900n), debt("bob", "cat", 100n)]);
  const ann = balancesFor("ann", debts);
  assert.equal(ann.get("bob")?.get("EUR"), 2500n);
  assert.equal(ann.get("cat")?.get("EUR"), -900n);
  assert.equal(ann.size, 2);
});

test("an expense row says you lent, you owe, or not involved", () => {
  const shares = [{ userId: "ann", shareMinor: 6200n }, { userId: "bob", shareMinor: 6200n }, { userId: null, shareMinor: 100n }];
  assert.deepEqual(expenseInvolvement("ann", "ann", shares), { kind: "LENT", amountMinor: 6300n });
  assert.deepEqual(expenseInvolvement("bob", "ann", shares), { kind: "BORROWED", amountMinor: 6200n });
  assert.deepEqual(expenseInvolvement("cat", "ann", shares), { kind: "NOT_INVOLVED", amountMinor: 0n });
  assert.deepEqual(expenseInvolvement("ann", "ann", [{ userId: "ann", shareMinor: 100n }]), { kind: "NOT_INVOLVED", amountMinor: 0n });
});

// --- Routes against PostgreSQL -----------------------------------------------------------------

const MIGRATIONS = [
  "0001_accounts.sql",
  "0002_friends_ready_accounts.sql",
  "0003_social_and_v2_expenses.sql",
  "0004_activity_and_google_avatar_sync.sql",
  "0005_balances_payments_rates.sql",
  "0006_outbox_projection_and_lookups.sql",
  "0007_push_and_reminders.sql",
  "0008_groups.sql",
  "0009_profile_character.sql",
];

// owner–friend and friend–member are friends; owner and member are not; stranger knows nobody.
interface Users { owner: string; friend: string; member: string; stranger: string }

async function withGroups(run: (sql: Database, env: WorkerEnv, users: Users) => Promise<void>): Promise<void> {
  const admin = postgres(databaseUrl!, { max: 1, prepare: false, onnotice: () => {} });
  const schema = `setry_groups_${crypto.randomUUID().replaceAll("-", "")}`;
  const scopedUrl = new URL(databaseUrl!);
  scopedUrl.searchParams.set("options", `-csearch_path=${schema},public`);
  let sql: Database | undefined;
  try {
    await admin.unsafe(`CREATE SCHEMA ${schema}`);
    sql = postgres(scopedUrl.toString(), { max: 4, prepare: false, onnotice: () => {} });
    for (const name of MIGRATIONS) {
      await sql.unsafe(await readFile(new URL(`../../postgres-migrations/${name}`, import.meta.url), "utf8"));
    }
    const users = {} as Users;
    for (const name of ["owner", "friend", "member", "stranger"] as const) {
      const [user] = await sql`INSERT INTO users (firebase_uid, status) VALUES (${`firebase-${name}`}, 'ACTIVE') RETURNING id::text`;
      users[name] = String(user.id);
      await sql`
        INSERT INTO profiles (user_id, username, username_normalized, display_name)
        VALUES (${users[name]}::uuid, ${`grp_${name}`}, ${`grp_${name}`}, ${name})
      `;
    }
    for (const [a, b] of [[users.owner, users.friend], [users.friend, users.member]]) {
      await sql`
        INSERT INTO friendships (user_low_id, user_high_id)
        VALUES (LEAST(${a}::uuid, ${b}::uuid), GREATEST(${a}::uuid, ${b}::uuid))
      `;
    }
    await sql`
      INSERT INTO exchange_rates (base_currency, quote_currency, rate_date, rate_scaled, source)
      VALUES ('USD', 'EUR', '2026-12-15', 850000000, 'test')
    `;
    await run(sql, {
      ACCOUNT_FOUNDATION_ENABLED: "true",
      V2_EXPENSES_ENABLED: "true",
      FRIENDS_ENABLED: "true",
      ACTIVITY_ENABLED: "true",
      PUBLIC_WEB_BASE_URL: "https://setry.app",
      HYPERDRIVE: { connectionString: scopedUrl.toString() },
    }, users);
  } finally {
    if (sql) await sql.end();
    await admin.unsafe(`DROP SCHEMA IF EXISTS ${schema} CASCADE`);
    await admin.end();
  }
}

function identity(principal: string): VerifiedIdentity {
  const now = Math.floor(Date.now() / 1000);
  return {
    principal,
    issuedAt: now,
    authenticatedAt: now,
    provider: "GOOGLE",
    claimChecks: {
      algorithmAllowed: true, keyResolved: true, issuerValid: true, audienceValid: true, subjectPresent: true,
      issuedAtValid: true, expiryValid: true, emailPresent: false, emailVerified: false,
    },
  };
}

function request(method: string, path: string, body?: unknown): Request {
  return new Request(`https://api.setry.app${path}`, {
    method,
    headers: { "Content-Type": "application/json", "Idempotency-Key": `groups-test-${crypto.randomUUID()}` },
    body: body === undefined ? undefined : JSON.stringify(body),
  });
}

type Handler = (request: Request, env: WorkerEnv, identity: VerifiedIdentity, requestId: string) => Promise<Response>;

async function call(handler: Handler, env: WorkerEnv, who: string, method: string, path: string, body?: unknown) {
  const response = await handler(request(method, path, body), env, identity(`firebase-${who}`), "test");
  return { status: response.status, body: await response.json() as any };
}

/** EUR 120.50 paid by [payer]; each of the two people's share is 60.25. */
function dinner(groupId: string | null, payer: string, other: string, otherSource: string) {
  return validExpensePayload({
    groupId,
    participants: [
      { id: "participant_1", name: "Payer", displayNameSnapshot: "Payer", linkedUserId: payer, source: "SELF", creationOrder: 0 },
      { id: "participant_2", name: "Other", displayNameSnapshot: "Other", linkedUserId: other, source: otherSource, creationOrder: 1 },
    ],
    guestAccess: { passcode: "ABCD" },
  });
}

test("members add only their own friends, see each other, and outsiders see nothing", {
  skip: skipReason,
}, async () => withGroups(async (_sql, env, users) => {
  const created = await call(handleGroupsRequest, env, "owner", "POST", "/v2/groups?currency=EUR", {
    name: "  Trip to Paris ", kind: "TRIP", memberUserIds: [users.friend],
  });
  assert.equal(created.status, 201, JSON.stringify(created.body));
  const groupId = created.body.group.id;
  assert.equal(created.body.group.name, "Trip to Paris");
  assert.deepEqual(created.body.group.members.map((m: any) => m.userId), [users.owner, users.friend]);

  // The owner is not the member's friend; the friend is.
  const refused = await call(handleGroupsRequest, env, "owner", "POST", `/v2/groups/${groupId}/members`, { userIds: [users.member] });
  assert.equal(refused.status, 409);
  assert.equal(refused.body.error.code, "GROUP_MEMBER_NOT_ELIGIBLE");
  const added = await call(handleGroupsRequest, env, "friend", "POST", `/v2/groups/${groupId}/members`, { userIds: [users.member] });
  assert.equal(added.status, 200, JSON.stringify(added.body));
  assert.equal(added.body.group.members.length, 3);

  const ownerView = await call(handleGroupsRequest, env, "owner", "GET", `/v2/groups/${groupId}`);
  const memberRow = ownerView.body.group.members.find((m: any) => m.userId === users.member);
  assert.equal(memberRow.displayName, "member");
  assert.equal(memberRow.isFriend, false);

  assert.equal((await call(handleGroupsRequest, env, "stranger", "GET", `/v2/groups/${groupId}`)).status, 404);
  assert.equal((await call(handleGroupsRequest, env, "stranger", "POST", `/v2/groups/${groupId}/members`, { userIds: [users.stranger] })).status, 404);
  assert.equal((await call(handleGroupsRequest, env, "owner", "POST", "/v2/groups", { name: "", kind: "TRIP", memberUserIds: [] })).status, 400);
  assert.equal((await call(handleGroupsRequest, env, "owner", "POST", "/v2/groups", { name: "X", kind: "PARTY", memberUserIds: [] })).status, 400);

  // The added member gets an Activity note that opens the group.
  await projectActivityEvents(_sql);
  const feed = await call(handleActivityRequest, env, "member", "GET", "/v2/activity");
  const note = feed.body.events.find((event: any) => event.type === "GROUP_MEMBER_ADDED");
  assert.deepEqual(note.target, { kind: "GROUP", id: groupId });
  assert.deepEqual(note.group, { id: groupId, name: "Trip to Paris" });
  assert.equal(note.actor.userId, users.friend);
}));

test("group expenses and payments give per-pair balances that gate leaving", {
  skip: skipReason,
}, async () => withGroups(async (_sql, env, users) => {
  const created = await call(handleGroupsRequest, env, "owner", "POST", "/v2/groups?currency=EUR", {
    name: "Flat", kind: "FLAT", memberUserIds: [users.friend],
  });
  const groupId = created.body.group.id;
  await call(handleGroupsRequest, env, "friend", "POST", `/v2/groups/${groupId}/members`, { userIds: [users.member] });

  // GROUP_MEMBER needs a group, and a stranger is not a member.
  const noGroup = await handleExpenseRequest(request("POST", "/v2/expenses", dinner(null, users.owner, users.member, "GROUP_MEMBER")), env, identity("firebase-owner"), "t");
  assert.equal(noGroup.status, 400);
  const outsider = await handleExpenseRequest(request("POST", "/v2/expenses", dinner(groupId, users.owner, users.stranger, "GROUP_MEMBER")), env, identity("firebase-owner"), "t");
  assert.equal(outsider.status, 409);
  const notMember = await handleExpenseRequest(request("POST", "/v2/expenses", dinner(groupId, users.stranger, users.owner, "GROUP_MEMBER")), env, identity("firebase-stranger"), "t");
  assert.equal(notMember.status, 404);

  // Owner pays for the member (not a friend); friend pays for the member (a friend).
  const ownerSaved = await handleExpenseRequest(request("POST", "/v2/expenses", dinner(groupId, users.owner, users.member, "GROUP_MEMBER")), env, identity("firebase-owner"), "t");
  assert.equal(ownerSaved.status, 201, JSON.stringify(await ownerSaved.clone().json()));
  const ownerExpenseId = (await ownerSaved.json() as any).expenseId;
  const friendSaved = await handleExpenseRequest(request("POST", "/v2/expenses", dinner(groupId, users.friend, users.member, "FRIEND")), env, identity("firebase-friend"), "t");
  assert.equal(friendSaved.status, 201);

  const detail = await call(handleGroupsRequest, env, "owner", "GET", `/v2/groups/${groupId}?currency=EUR`);
  assert.equal(detail.status, 200);
  assert.deepEqual(detail.body.group.spent, [{ currency: "EUR", amountMinor: 24100 }]);
  assert.deepEqual(detail.body.yourBalances, [{ currency: "EUR", amountMinor: 6025 }]);
  assert.deepEqual(detail.body.yourTotal, { currency: "EUR", amountMinor: 6025, approximate: false });
  assert.deepEqual(detail.body.withMembers.map((row: any) => [row.userId, row.balances]), [[users.member, [{ currency: "EUR", amountMinor: 6025 }]]]);
  assert.deepEqual(detail.body.betweenOthers.map((row: any) => [row.debtorUserId, row.creditorUserId, row.amountMinor]), [[users.member, users.friend, 6025]]);
  const kinds = detail.body.expenses.map((row: any) => [row.paidBy.isYou, row.you.kind, row.you.amountMinor]);
  assert.deepEqual(kinds, [[false, "NOT_INVOLVED", 0], [true, "LENT", 6025]]);

  // A member who is not in the expense can still open it from the group.
  const friendReads = await handleExpenseRequest(request("GET", `/v2/expenses/${ownerExpenseId}`), env, identity("firebase-friend"), "t");
  assert.equal(friendReads.status, 200);
  assert.equal((await handleExpenseRequest(request("GET", `/v2/expenses/${ownerExpenseId}`), env, identity("firebase-stranger"), "t")).status, 404);

  const list = await call(handleGroupsRequest, env, "member", "GET", "/v2/groups?currency=EUR");
  assert.equal(list.body.groups[0].memberCount, 3);
  assert.deepEqual(list.body.groups[0].balances, [{ currency: "EUR", amountMinor: -12050 }]);
  assert.deepEqual(list.body.overall, { currency: "EUR", owedToYouMinor: 0, youOweMinor: 12050, approximate: false });

  // Nobody with an open balance leaves.
  const ownerLeave = await call(handleGroupsRequest, env, "owner", "POST", `/v2/groups/${groupId}/leave`);
  assert.equal(ownerLeave.status, 409);
  assert.equal(ownerLeave.body.error.code, "GROUP_BALANCE_NOT_SETTLED");

  // The member settles with the owner inside the group, though they are not friends.
  const pay = (amountMinor: number, extra: Record<string, unknown> = { groupId }) => call(handleBalancesRequest, env, "member", "POST", "/v2/payments", {
    friendUserId: users.owner, direction: "YOU_PAID", amountMinor, currency: "EUR", method: "CASH", ...extra,
  });
  assert.equal((await pay(6025, {})).status, 404);
  assert.equal((await pay(6026)).status, 409);
  const paid = await pay(6025);
  assert.equal(paid.status, 201, JSON.stringify(paid.body));

  const settled = await call(handleGroupsRequest, env, "owner", "GET", `/v2/groups/${groupId}?currency=EUR`);
  assert.deepEqual(settled.body.yourBalances, []);
  assert.equal(settled.body.yourTotal.amountMinor, 0);
  assert.deepEqual(settled.body.withMembers, []);

  const left = await call(handleGroupsRequest, env, "owner", "POST", `/v2/groups/${groupId}/leave`);
  assert.deepEqual(left.body, { left: true, groupDeleted: false });
  assert.equal((await call(handleGroupsRequest, env, "owner", "GET", `/v2/groups/${groupId}`)).status, 404);
  assert.equal((await call(handleGroupsRequest, env, "owner", "GET", "/v2/groups")).body.groups.length, 0);
}));

test("the last member leaving deletes the group", {
  skip: skipReason,
}, async () => withGroups(async (sql, env) => {
  const created = await call(handleGroupsRequest, env, "owner", "POST", "/v2/groups", { name: "Gift", kind: "GIFT", memberUserIds: [] });
  const groupId = created.body.group.id;
  const left = await call(handleGroupsRequest, env, "owner", "POST", `/v2/groups/${groupId}/leave`);
  assert.deepEqual(left.body, { left: true, groupDeleted: true });
  const [group] = await sql`SELECT state FROM groups WHERE id = ${groupId}::uuid`;
  assert.equal(group.state, "DELETED");
}));

test("activity notes carry who paid, your part, the group and the picked character", {
  skip: skipReason,
}, async () => withGroups(async (sql, env, users) => {
  const created = await call(handleGroupsRequest, env, "owner", "POST", "/v2/groups?currency=EUR", {
    name: "Flat", kind: "FLAT", memberUserIds: [users.friend],
  });
  const groupId = created.body.group.id;

  const picked = await call(handleAccountRequest, env, "owner", "PUT", "/v2/profile/character", { character: "CLOVER" });
  assert.equal(picked.status, 200, JSON.stringify(picked.body));
  assert.equal(picked.body.character, "CLOVER");
  assert.equal((await call(handleAccountRequest, env, "owner", "PUT", "/v2/profile/character", { character: "DRAGON" })).status, 400);
  assert.equal((await call(handleAccountRequest, env, "friend", "GET", "/v2/profile")).body.character, null);

  const saved = await handleExpenseRequest(request("POST", "/v2/expenses", dinner(groupId, users.owner, users.friend, "FRIEND")), env, identity("firebase-owner"), "t");
  assert.equal(saved.status, 201);
  const paid = await call(handleBalancesRequest, env, "friend", "POST", "/v2/payments", {
    friendUserId: users.owner, direction: "YOU_PAID", amountMinor: 6025, currency: "EUR", method: "CASH", groupId,
  });
  assert.equal(paid.status, 201, JSON.stringify(paid.body));
  await projectActivityEvents(sql);

  const friendFeed = await call(handleActivityRequest, env, "friend", "GET", "/v2/activity");
  const expenseNote = friendFeed.body.events.find((event: any) => event.type === "EXPENSE_CREATED");
  assert.equal(expenseNote.expense.groupName, "Flat");
  assert.deepEqual(expenseNote.expense.paidBy, { displayName: "Payer", isYou: false });
  assert.deepEqual(expenseNote.expense.you, { kind: "BORROWED", amountMinor: 6025 });
  assert.equal(expenseNote.actor.character, "CLOVER");

  const ownerFeed = await call(handleActivityRequest, env, "owner", "GET", "/v2/activity");
  const paymentNote = ownerFeed.body.events.find((event: any) => event.type === "PAYMENT_RECORDED");
  assert.equal(paymentNote.payment.groupName, "Flat");
  assert.equal(paymentNote.actor.character, null);

  const members = (await call(handleGroupsRequest, env, "friend", "GET", `/v2/groups/${groupId}`)).body.group.members;
  assert.equal(members.find((m: any) => m.userId === users.owner).character, "CLOVER");
}));
