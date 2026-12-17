import assert from "node:assert/strict";
import { readFile } from "node:fs/promises";
import test from "node:test";
import postgres from "postgres";
import {
  blockUser,
  consumeInvite,
  createInvite,
  listFriendRequests,
  listFriends,
  resolveFriendRequest,
  searchExactUsername,
  sendFriendRequest,
  unblockUser,
} from "../../src/friends/services";
import { safeRouteName } from "../../src/friends/routes";
import { eraseSocialAccountState } from "../../src/v2/account";
import { normalizeUsername } from "../../src/friends/validation";
import { V2HttpError } from "../../src/v2/platform";
import type { WorkerEnv } from "../../src/v2/types";

const databaseUrl = process.env.TEST_DATABASE_URL;
const acknowledged = process.env.MIGRATION_TEST_ACK === "1";
const skipReason = !databaseUrl || !acknowledged
  ? "Set TEST_DATABASE_URL and MIGRATION_TEST_ACK=1"
  : false;
type Database = ReturnType<typeof postgres>;

const env: WorkerEnv = {
  FRIEND_SAFETY_LIMIT: "2000",
  FRIEND_SEARCHES_PER_MINUTE: "30",
  FRIEND_REQUESTS_PER_DAY: "20",
  FRIEND_INVITES_PER_DAY: "10",
  PUBLIC_WEB_BASE_URL: "https://setry.app",
};

async function migrations(): Promise<string[]> {
  return Promise.all(["0001_accounts.sql", "0002_friends_ready_accounts.sql", "0003_social_and_v2_expenses.sql", "0004_activity_and_google_avatar_sync.sql", "0005_balances_payments_rates.sql", "0006_outbox_projection_and_lookups.sql", "0007_push_and_reminders.sql", "0008_groups.sql", "0009_profile_character.sql"]
    .map((name) => readFile(new URL(`../../postgres-migrations/${name}`, import.meta.url), "utf8")));
}

async function withSocial(run: (sql: Database, users: Record<string, string>) => Promise<void>): Promise<void> {
  const admin = postgres(databaseUrl!, { max: 1, prepare: false });
  const schema = `setry_service_${crypto.randomUUID().replaceAll("-", "")}`;
  const scopedUrl = new URL(databaseUrl!);
  scopedUrl.searchParams.set("options", `-csearch_path=${schema},public`);
  let sql: Database | undefined;
  try {
    await admin.unsafe(`CREATE SCHEMA ${schema}`);
    sql = postgres(scopedUrl.toString(), { max: 8, prepare: false });
    for (const migration of await migrations()) await sql.unsafe(migration);
    const names = ["alice", "bob", "charlie", "daria", "ernest"];
    const users: Record<string, string> = {};
    for (const name of names) {
      const [user] = await sql`
        INSERT INTO users (firebase_uid, status) VALUES (${`firebase-${name}`}, 'ACTIVE')
        RETURNING id::text
      `;
      users[name] = String(user.id);
      await sql`
        INSERT INTO profiles (user_id, username, username_normalized, display_name)
        VALUES (${users[name]}::uuid, ${name}, ${name}, ${name[0].toUpperCase() + name.slice(1)})
      `;
    }
    await run(sql, users);
  } finally {
    if (sql) await sql.end();
    await admin.unsafe(`DROP SCHEMA IF EXISTS ${schema} CASCADE`);
    await admin.end();
  }
}

function context(sql: Database, userId: string, overrides: WorkerEnv = {}) {
  return {
    sql,
    account: { userId, username: "actor", displayName: "Actor", avatarAvailable: false },
    env: { ...env, ...overrides },
  };
}

function mutationRequest(key: string): Request {
  return new Request("https://api.setry.app/v2/mutation", {
    method: "POST",
    headers: { "Idempotency-Key": key },
  });
}

test("username normalization is exact and rejects ambiguous forms", () => {
  assert.equal(normalizeUsername(" Alice_7 "), "alice_7");
  assert.equal(normalizeUsername("a"), null);
  assert.equal(normalizeUsername("alice__7"), null);
  assert.equal(normalizeUsername("7alice"), null);
});

test("social log route names never contain tokens or user identifiers", () => {
  assert.equal(safeRouteName("/v2/friend-invites/raw-secret-token/accept"), "/v2/friend-invites/:token");
  assert.equal(safeRouteName(`/v2/friends/${crypto.randomUUID()}`), "/v2/friends/:userId");
  assert.equal(safeRouteName(`/v2/users/${crypto.randomUUID()}/avatar`), "/v2/users/:userId/avatar");
});

test("duplicate and reciprocal requests converge, with replay and mismatch protection", {
  skip: skipReason,
}, async () => withSocial(async (sql, users) => {
  const alice = context(sql, users.alice);
  const bob = context(sql, users.bob);
  const sent = await sendFriendRequest(alice, mutationRequest("alice-send-bob-0001"), users.bob);
  assert.equal(sent.status, 201);
  const replay = await sendFriendRequest(alice, mutationRequest("alice-send-bob-0001"), users.bob);
  assert.deepEqual(replay, sent);

  await assert.rejects(
    sendFriendRequest(alice, mutationRequest("alice-send-bob-0001"), users.charlie),
    (error: unknown) => error instanceof V2HttpError && error.code === "IDEMPOTENCY_KEY_REUSED",
  );
  const reciprocal = await sendFriendRequest(bob, mutationRequest("bob-send-alice-0001"), users.alice);
  assert.equal(reciprocal.body.relationshipState, "FRIEND");
  const [state] = await sql`
    SELECT count(*)::int AS friendship_count,
           (SELECT count(*)::int FROM friend_requests WHERE status = 'PENDING') AS pending_count
    FROM friendships
  `;
  assert.deepEqual(state, { friendship_count: 1, pending_count: 0 });
}));

test("request authorization, decline cooldown, exact count, and enumeration protection", {
  skip: skipReason,
}, async () => withSocial(async (sql, users) => {
  const sent = await sendFriendRequest(
    context(sql, users.alice),
    mutationRequest("alice-send-bob-0002"),
    users.bob,
  );
  const requestId = String(sent.body.requestId);
  await assert.rejects(
    resolveFriendRequest(context(sql, users.charlie), mutationRequest("charlie-idor-0001"), requestId, "ACCEPT"),
    (error: unknown) => error instanceof V2HttpError && error.status === 404,
  );
  const declined = await resolveFriendRequest(
    context(sql, users.bob),
    mutationRequest("bob-decline-alice-1"),
    requestId,
    "DECLINE",
  );
  assert.ok(declined.body.retryAfter);
  await assert.rejects(
    sendFriendRequest(context(sql, users.alice), mutationRequest("alice-send-bob-0003"), users.bob),
    (error: unknown) => error instanceof V2HttpError && error.code === "REQUEST_COOLDOWN_ACTIVE",
  );

  const charlieToBob = await sendFriendRequest(
    context(sql, users.charlie),
    mutationRequest("charlie-send-bob01"),
    users.bob,
  );
  const charlieToBobId = String(charlieToBob.body.requestId);
  const incomingSearch = await searchExactUsername(context(sql, users.bob), "charlie");
  const incomingResult = incomingSearch.body.result as Record<string, unknown>;
  assert.equal(incomingResult.relationshipState, "INCOMING_REQUEST");
  assert.equal(incomingResult.pendingRequestId, charlieToBobId);
  const outgoingSearch = await searchExactUsername(context(sql, users.charlie), "bob");
  const outgoingResult = outgoingSearch.body.result as Record<string, unknown>;
  assert.equal(outgoingResult.relationshipState, "OUTGOING_REQUEST");
  assert.equal(outgoingResult.pendingRequestId, charlieToBobId);
  const unrelatedSearch = await searchExactUsername(context(sql, users.alice), "charlie");
  const unrelatedResult = unrelatedSearch.body.result as Record<string, unknown>;
  assert.equal(unrelatedResult.relationshipState, "NONE");
  assert.equal(unrelatedResult.pendingRequestId, null);
  const [expiredRequest] = await sql`
    INSERT INTO friend_requests (requester_id, recipient_id, created_at, expires_at)
    VALUES (${users.daria}::uuid, ${users.bob}::uuid, now() - interval '31 days', now() - interval '1 day')
    RETURNING id::text
  `;
  const page = await listFriendRequests(
    context(sql, users.bob),
    new URL("https://api.setry.app/v2/friend-requests?direction=incoming&limit=1"),
  );
  assert.equal(page.body.pendingIncomingCount, 1);
  assert.equal((page.body.items as unknown[]).length, 1);
  const [expired] = await sql`SELECT status FROM friend_requests WHERE id = ${String(expiredRequest.id)}::uuid`;
  assert.equal(expired.status, "EXPIRED");

  await blockUser(context(sql, users.charlie), mutationRequest("charlie-block-daria"), users.daria);
  const hiddenFromBlocker = await searchExactUsername(context(sql, users.charlie), "daria");
  const hiddenFromBlocked = await searchExactUsername(context(sql, users.daria), "charlie");
  assert.deepEqual(hiddenFromBlocker.body, { result: null });
  assert.deepEqual(hiddenFromBlocked.body, { result: null });
  await sql`UPDATE users SET status = 'DELETED', deleted_at = now() WHERE id = ${users.ernest}::uuid`;
  const hiddenDeleted = await searchExactUsername(context(sql, users.alice), "ernest");
  assert.deepEqual(hiddenDeleted.body, { result: null });
  await assert.rejects(
    searchExactUsername(context(sql, users.alice, { FRIEND_SEARCHES_PER_MINUTE: "1" }), "bob"),
    (error: unknown) => error instanceof V2HttpError && error.code === "RATE_LIMITED",
  );
}));

test("friend pages use opaque keyset cursors and the safety limit blocks acceptance", {
  skip: skipReason,
}, async () => withSocial(async (sql, users) => {
  for (const other of [users.bob, users.charlie, users.daria]) {
    await sql`
      INSERT INTO friendships (user_low_id, user_high_id)
      VALUES (LEAST(${users.alice}::uuid, ${other}::uuid), GREATEST(${users.alice}::uuid, ${other}::uuid))
    `;
  }
  await sql`
    INSERT INTO friend_usage (owner_user_id, friend_user_id, last_used_at)
    VALUES (${users.alice}::uuid, ${users.charlie}::uuid, now())
  `;
  const first = await listFriends(
    context(sql, users.alice),
    new URL("https://api.setry.app/v2/friends?limit=2"),
  );
  assert.equal((first.body.items as unknown[]).length, 2);
  assert.deepEqual((first.body.items as Array<{ userId: string }>).map((item) => item.userId), [
    users.charlie,
    users.bob,
  ]);
  assert.equal(typeof first.body.nextCursor, "string");
  assert.doesNotMatch(String(first.body.nextCursor), /^[0-9a-f-]{36}$/iu);
  const second = await listFriends(
    context(sql, users.alice),
    new URL(`https://api.setry.app/v2/friends?limit=2&cursor=${first.body.nextCursor}`),
  );
  assert.equal((second.body.items as unknown[]).length, 1);
  assert.equal((second.body.items as Array<{ userId: string }>)[0].userId, users.daria);

  await sql`
    INSERT INTO friendships (user_low_id, user_high_id)
    VALUES (LEAST(${users.bob}::uuid, ${users.daria}::uuid), GREATEST(${users.bob}::uuid, ${users.daria}::uuid))
  `;

  const sent = await sendFriendRequest(
    context(sql, users.ernest),
    mutationRequest("ernest-send-bob-01"),
    users.bob,
  );
  await assert.rejects(
    resolveFriendRequest(
      context(sql, users.bob, { FRIEND_SAFETY_LIMIT: "1" }),
      mutationRequest("bob-accept-ernest1"),
      String(sent.body.requestId),
      "ACCEPT",
    ),
    (error: unknown) => error instanceof V2HttpError && error.code === "FRIEND_LIMIT_REACHED",
  );
}));

test("one-time invitation consumption has exactly one concurrent winner", {
  skip: skipReason,
}, async () => withSocial(async (sql, users) => {
  const created = await createInvite(context(sql, users.alice), mutationRequest("alice-invite-create1"));
  const token = String(created.body.token);
  assert.equal(token.length, 43);
  const [stored] = await sql`
    SELECT octet_length(token_hash)::int AS hash_bytes,
           to_jsonb(friend_invites) ? 'token' AS has_token
    FROM friend_invites LIMIT 1
  `;
  assert.deepEqual(stored, { hash_bytes: 32, has_token: false });

  const attempts = [
    { userId: users.bob, key: "bob-accept-invite01" },
    { userId: users.charlie, key: "charlie-accept-inv" },
  ];
  const outcomes = await Promise.allSettled(attempts.map((attempt) =>
    consumeInvite(context(sql, attempt.userId), mutationRequest(attempt.key), token, "ACCEPT")));
  assert.equal(outcomes.filter((outcome) => outcome.status === "fulfilled").length, 1);
  assert.equal(outcomes.filter((outcome) => outcome.status === "rejected").length, 1);
  const winnerIndex = outcomes.findIndex((outcome) => outcome.status === "fulfilled");
  const replay = await consumeInvite(
    context(sql, attempts[winnerIndex].userId),
    mutationRequest(attempts[winnerIndex].key),
    token,
    "ACCEPT",
  );
  assert.equal(replay.body.inviteState, "ACCEPTED");
  const [invite] = await sql`
    SELECT state, accepted_by_user_id::text AS accepted_by_user_id FROM friend_invites LIMIT 1
  `;
  assert.equal(invite.state, "ACCEPTED");
  assert.ok([users.bob, users.charlie].includes(String(invite.accepted_by_user_id)));
}));

test("accept and block races always converge to blocked with no friendship", {
  skip: skipReason,
}, async () => withSocial(async (sql, users) => {
  const sent = await sendFriendRequest(
    context(sql, users.alice),
    mutationRequest("alice-send-bob-race1"),
    users.bob,
  );
  await Promise.allSettled([
    resolveFriendRequest(
      context(sql, users.bob),
      mutationRequest("bob-accept-race-0001"),
      String(sent.body.requestId),
      "ACCEPT",
    ),
    blockUser(
      context(sql, users.alice),
      mutationRequest("alice-block-race001"),
      users.bob,
    ),
  ]);
  const [state] = await sql`
    SELECT
      (SELECT count(*)::int FROM blocked_users
       WHERE blocker_id = ${users.alice}::uuid AND blocked_id = ${users.bob}::uuid) AS blocks,
      (SELECT count(*)::int FROM friendships
       WHERE user_low_id = LEAST(${users.alice}::uuid, ${users.bob}::uuid)
         AND user_high_id = GREATEST(${users.alice}::uuid, ${users.bob}::uuid)) AS friendships,
      (SELECT count(*)::int FROM friend_requests
       WHERE pair_low_id = LEAST(${users.alice}::uuid, ${users.bob}::uuid)
         AND pair_high_id = GREATEST(${users.alice}::uuid, ${users.bob}::uuid)
         AND status = 'PENDING') AS pending
  `;
  assert.deepEqual(state, { blocks: 1, friendships: 0, pending: 0 });
}));

test("request mutations enforce actor roles and cancellation is requester-only", {
  skip: skipReason,
}, async () => withSocial(async (sql, users) => {
  const sent = await sendFriendRequest(
    context(sql, users.alice),
    mutationRequest("alice-authz-send-01"),
    users.bob,
  );
  const requestId = String(sent.body.requestId);
  await assert.rejects(
    resolveFriendRequest(context(sql, users.charlie), mutationRequest("charlie-authz-cancel"), requestId, "CANCEL"),
    (error: unknown) => error instanceof V2HttpError && error.status === 404,
  );
  await assert.rejects(
    resolveFriendRequest(context(sql, users.alice), mutationRequest("alice-authz-accept1"), requestId, "ACCEPT"),
    (error: unknown) => error instanceof V2HttpError && error.status === 404,
  );
  const cancelled = await resolveFriendRequest(
    context(sql, users.alice),
    mutationRequest("alice-authz-cancel1"),
    requestId,
    "CANCEL",
  );
  assert.equal(cancelled.body.relationshipState, "NONE");
  const [stored] = await sql`SELECT status FROM friend_requests WHERE id = ${requestId}::uuid`;
  assert.equal(stored.status, "CANCELLED");
}));

test("blocking removes friendship and requests, while unblocking never restores them", {
  skip: skipReason,
}, async () => withSocial(async (sql, users) => {
  await sql`
    INSERT INTO friendships (user_low_id, user_high_id)
    VALUES (LEAST(${users.alice}::uuid, ${users.bob}::uuid), GREATEST(${users.alice}::uuid, ${users.bob}::uuid))
  `;
  await sql`
    INSERT INTO friend_requests (requester_id, recipient_id)
    VALUES (${users.alice}::uuid, ${users.charlie}::uuid)
  `;
  await blockUser(context(sql, users.alice), mutationRequest("alice-block-cleanup1"), users.bob);
  await blockUser(context(sql, users.alice), mutationRequest("alice-block-cleanup2"), users.charlie);
  const [blocked] = await sql`
    SELECT
      (SELECT count(*)::int FROM friendships) AS friendships,
      (SELECT count(*)::int FROM friend_requests WHERE status = 'PENDING') AS pending,
      (SELECT count(*)::int FROM blocked_users) AS blocks
  `;
  assert.deepEqual(blocked, { friendships: 0, pending: 0, blocks: 2 });

  await unblockUser(context(sql, users.alice), mutationRequest("alice-unblock-clean1"), users.bob);
  await unblockUser(context(sql, users.alice), mutationRequest("alice-unblock-clean2"), users.charlie);
  const [unblocked] = await sql`
    SELECT
      (SELECT count(*)::int FROM friendships) AS friendships,
      (SELECT count(*)::int FROM friend_requests WHERE status = 'PENDING') AS pending,
      (SELECT count(*)::int FROM blocked_users) AS blocks
  `;
  assert.deepEqual(unblocked, { friendships: 0, pending: 0, blocks: 0 });
}));

test("invites reject self-resolution and expire before consumption", {
  skip: skipReason,
}, async () => withSocial(async (sql, users) => {
  const created = await createInvite(context(sql, users.alice), mutationRequest("alice-invite-self001"));
  const token = String(created.body.token);
  await assert.rejects(
    consumeInvite(context(sql, users.alice), mutationRequest("alice-invite-self-use"), token, "ACCEPT"),
    (error: unknown) => error instanceof V2HttpError && error.code === "INVITE_UNAVAILABLE",
  );
  await sql`
    UPDATE friend_invites
    SET created_at = now() - interval '31 days', expires_at = now() - interval '1 day'
  `;
  await assert.rejects(
    consumeInvite(context(sql, users.bob), mutationRequest("bob-invite-expired1"), token, "ACCEPT"),
    (error: unknown) => error instanceof V2HttpError && error.status === 410,
  );
  const [invite] = await sql`SELECT state FROM friend_invites LIMIT 1`;
  assert.equal(invite.state, "EXPIRED");
}));

test("friend cursor remains duplicate-free when another friendship is inserted", {
  skip: skipReason,
}, async () => withSocial(async (sql, users) => {
  for (const other of [users.bob, users.charlie, users.daria]) {
    await sql`
      INSERT INTO friendships (user_low_id, user_high_id)
      VALUES (LEAST(${users.alice}::uuid, ${other}::uuid), GREATEST(${users.alice}::uuid, ${other}::uuid))
    `;
  }
  const first = await listFriends(context(sql, users.alice), new URL("https://api.setry.app/v2/friends?limit=1"));
  const firstIds = (first.body.items as Array<{ userId: string }>).map((item) => item.userId);
  await sql`
    INSERT INTO friendships (user_low_id, user_high_id)
    VALUES (LEAST(${users.alice}::uuid, ${users.ernest}::uuid), GREATEST(${users.alice}::uuid, ${users.ernest}::uuid))
  `;
  const second = await listFriends(
    context(sql, users.alice),
    new URL(`https://api.setry.app/v2/friends?limit=4&cursor=${first.body.nextCursor}`),
  );
  const secondIds = (second.body.items as Array<{ userId: string }>).map((item) => item.userId);
  assert.equal(new Set([...firstIds, ...secondIds]).size, firstIds.length + secondIds.length);
  assert.equal(firstIds.some((id) => secondIds.includes(id)), false);
}));

test("account erasure removes social state and unlinks immutable expense snapshots", {
  skip: skipReason,
}, async () => withSocial(async (sql, users) => {
  await sql`
    INSERT INTO friendships (user_low_id, user_high_id)
    VALUES (LEAST(${users.alice}::uuid, ${users.bob}::uuid), GREATEST(${users.alice}::uuid, ${users.bob}::uuid))
  `;
  await sql`INSERT INTO blocked_users (blocker_id, blocked_id) VALUES (${users.alice}::uuid, ${users.charlie}::uuid)`;
  await sql`
    INSERT INTO friend_usage (owner_user_id, friend_user_id, last_used_at)
    VALUES (${users.bob}::uuid, ${users.alice}::uuid, now())
  `;
  await sql`
    INSERT INTO friend_invites (inviter_id, token_hash)
    VALUES (${users.alice}::uuid, ${crypto.getRandomValues(new Uint8Array(32))})
  `;
  const [expense] = await sql`
    INSERT INTO account_expenses
      (owner_user_id, legacy_expense_id, share_id, title, payload, currency, total_minor, snapshot_schema_version)
    VALUES
      (${users.bob}::uuid, ${crypto.randomUUID()}, 'erase-test-share', 'Dinner', '{}'::jsonb, 'USD', 0, 1)
    RETURNING id::text
  `;
  await sql`
    INSERT INTO expense_participants
      (expense_id, participant_ref, creation_order, linked_user_id, display_name_snapshot, source)
    VALUES (${String(expense.id)}::uuid, 'alice-ref', 0, ${users.alice}::uuid, 'Alice', 'FRIEND')
  `;

  await eraseSocialAccountState(sql, users.alice);
  const [state] = await sql`
    SELECT
      (SELECT count(*)::int FROM friendships WHERE user_low_id = ${users.alice}::uuid OR user_high_id = ${users.alice}::uuid) AS friendships,
      (SELECT count(*)::int FROM blocked_users WHERE blocker_id = ${users.alice}::uuid OR blocked_id = ${users.alice}::uuid) AS blocks,
      (SELECT count(*)::int FROM friend_usage WHERE owner_user_id = ${users.alice}::uuid OR friend_user_id = ${users.alice}::uuid) AS usage,
      (SELECT count(*)::int FROM friend_invites WHERE inviter_id = ${users.alice}::uuid) AS invites,
      (SELECT linked_user_id FROM expense_participants WHERE expense_id = ${String(expense.id)}::uuid) AS linked_user_id
  `;
  assert.deepEqual(state, { friendships: 0, blocks: 0, usage: 0, invites: 0, linked_user_id: null });
}));
