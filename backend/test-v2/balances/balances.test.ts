import assert from "node:assert/strict";
import { readFile } from "node:fs/promises";
import test from "node:test";
import postgres from "postgres";
import { projectActivityEvents } from "../../src/v2/activity";
import { discoveryDigest, emailHash, handleBalancesRequest } from "../../src/v2/balances";
import { handleExpenseRequest } from "../../src/v2/expense";
import { deliverPendingPushes, formatMinor, type PushMessage, type PushSender, type PushSendResult } from "../../src/v2/push";
import { convertedTotal, convertMinor, crossRateScaled, currencyDigits, divideHalfEven } from "../../src/v2/money";
import type { VerifiedIdentity, WorkerEnv } from "../../src/v2/types";
import { validExpensePayload } from "../../test/fixtures.js";

const databaseUrl = process.env.TEST_DATABASE_URL;
const acknowledged = process.env.MIGRATION_TEST_ACK === "1";
const skipReason = !databaseUrl || !acknowledged
  ? "Set TEST_DATABASE_URL and MIGRATION_TEST_ACK=1"
  : false;
type Database = ReturnType<typeof postgres>;

// --- Pure money math (no database) -------------------------------------------------------------

test("half-even division rounds ties to the even neighbour in both signs", () => {
  assert.equal(divideHalfEven(5n, 2n), 2n);
  assert.equal(divideHalfEven(7n, 2n), 4n);
  assert.equal(divideHalfEven(-5n, 2n), -2n);
  assert.equal(divideHalfEven(-7n, 2n), -4n);
  assert.equal(divideHalfEven(10n, 3n), 3n);
  assert.equal(divideHalfEven(11n, 3n), 4n);
});

test("conversion uses integer rates and each currency's decimals", () => {
  assert.equal(currencyDigits("USD"), 2);
  assert.equal(currencyDigits("JPY"), 0);
  // 10.00 EUR at 1 EUR = 1.17 USD → 11.70 USD.
  const eurToUsd = crossRateScaled(855_000_000n, 1_000_000_000n);
  assert.equal(convertMinor(1000n, 2, 2, eurToUsd), 1170n);
  // 1000 JPY at 155 JPY per USD → 6.45 USD (645.16… rounds to 645).
  const jpyToUsd = crossRateScaled(155_000_000_000n, 1_000_000_000n);
  assert.equal(convertMinor(1000n, 0, 2, jpyToUsd), 645n);
  // Negative balances convert symmetrically.
  assert.equal(convertMinor(-1000n, 2, 2, eurToUsd), -1170n);
});

test("a converted total adds every currency and says when it is approximate", () => {
  const rates = new Map([["EUR", 850_000_000n], ["UAH", 41_000_000_000n]]);
  assert.deepEqual(
    convertedTotal([{ currency: "USD", amountMinor: 2400n }], "USD", rates),
    { amountMinor: 2400n, approximate: false },
  );
  const mixed = convertedTotal(
    [{ currency: "USD", amountMinor: 2400n }, { currency: "EUR", amountMinor: 850n }],
    "USD",
    rates,
  );
  assert.deepEqual(mixed, { amountMinor: 3400n, approximate: true });
  assert.equal(convertedTotal([{ currency: "GBP", amountMinor: 100n }], "USD", rates), null);
});

test("contact digests are keyed and match the app's normalized email hash", async () => {
  const hash = await emailHash("  Person@Example.com ");
  assert.equal(hash, await emailHash("person@example.com"));
  const first = await discoveryDigest("key-one", hash);
  assert.equal(first, await discoveryDigest("key-one", hash));
  assert.notEqual(first, await discoveryDigest("key-two", hash));
  assert.match(first, /^[0-9a-f]{64}$/u);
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

interface Users { owner: string; friend: string; stranger: string }

async function withBalances(run: (sql: Database, env: WorkerEnv, users: Users) => Promise<void>): Promise<void> {
  const admin = postgres(databaseUrl!, { max: 1, prepare: false });
  const schema = `setry_balances_${crypto.randomUUID().replaceAll("-", "")}`;
  const scopedUrl = new URL(databaseUrl!);
  scopedUrl.searchParams.set("options", `-csearch_path=${schema},public`);
  let sql: Database | undefined;
  try {
    await admin.unsafe(`CREATE SCHEMA ${schema}`);
    sql = postgres(scopedUrl.toString(), { max: 4, prepare: false });
    for (const name of MIGRATIONS) {
      await sql.unsafe(await readFile(new URL(`../../postgres-migrations/${name}`, import.meta.url), "utf8"));
    }
    const users = {} as Users;
    for (const name of ["owner", "friend", "stranger"] as const) {
      const [user] = await sql`INSERT INTO users (firebase_uid, status) VALUES (${`firebase-${name}`}, 'ACTIVE') RETURNING id::text`;
      users[name] = String(user.id);
      await sql`
        INSERT INTO profiles (user_id, username, username_normalized, display_name)
        VALUES (${users[name]}::uuid, ${`bal_${name}`}, ${`bal_${name}`}, ${name})
      `;
    }
    await sql`
      INSERT INTO friendships (user_low_id, user_high_id)
      VALUES (LEAST(${users.owner}::uuid, ${users.friend}::uuid), GREATEST(${users.owner}::uuid, ${users.friend}::uuid))
    `;
    await sql`
      INSERT INTO exchange_rates (base_currency, quote_currency, rate_date, rate_scaled, source)
      VALUES ('USD', 'EUR', '2026-12-15', 850000000, 'test')
    `;
    await run(sql, {
      ACCOUNT_FOUNDATION_ENABLED: "true",
      V2_EXPENSES_ENABLED: "true",
      FRIENDS_ENABLED: "true",
      ACTIVITY_ENABLED: "true",
      CONTACT_DISCOVERY_KEY: "test-discovery-key",
      PUBLIC_WEB_BASE_URL: "https://setry.app",
      HYPERDRIVE: { connectionString: scopedUrl.toString() },
    }, users);
  } finally {
    if (sql) await sql.end();
    await admin.unsafe(`DROP SCHEMA IF EXISTS ${schema} CASCADE`);
    await admin.end();
  }
}

function identity(principal: string, verifiedEmail?: string): VerifiedIdentity {
  const now = Math.floor(Date.now() / 1000);
  return {
    principal,
    issuedAt: now,
    authenticatedAt: now,
    provider: "GOOGLE",
    verifiedEmail,
    claimChecks: {
      algorithmAllowed: true, keyResolved: true, issuerValid: true, audienceValid: true, subjectPresent: true,
      issuedAtValid: true, expiryValid: true, emailPresent: Boolean(verifiedEmail), emailVerified: Boolean(verifiedEmail),
    },
  };
}

let requestCounter = 0;
function request(method: string, path: string, body?: unknown): Request {
  requestCounter += 1;
  return new Request(`https://api.setry.app${path}`, {
    method,
    headers: { "Content-Type": "application/json", "Idempotency-Key": `balances-test-${requestCounter}-${crypto.randomUUID()}` },
    body: body === undefined ? undefined : JSON.stringify(body),
  });
}

async function call(env: WorkerEnv, who: string, method: string, path: string, body?: unknown, email?: string) {
  const response = await handleBalancesRequest(request(method, path, body), env, identity(`firebase-${who}`, email), "test");
  return { status: response.status, body: await response.json() as any };
}

async function saveDinner(env: WorkerEnv, users: Users): Promise<void> {
  // Fixture: EUR 120.50, owner paid, each share 60.25 → the friend owes the owner 60.25 EUR.
  const payload = validExpensePayload({
    participants: [
      { id: "participant_1", name: "Owner", displayNameSnapshot: "Owner", linkedUserId: users.owner, source: "SELF", creationOrder: 0 },
      { id: "participant_2", name: "Friend", displayNameSnapshot: "Friend", linkedUserId: users.friend, source: "FRIEND", creationOrder: 1 },
    ],
    guestAccess: { passcode: "ABCD" },
  });
  const saved = await handleExpenseRequest(request("POST", "/v2/expenses", payload), env, identity("firebase-owner"), "save");
  assert.equal(saved.status, 201, JSON.stringify(await saved.clone().json()));
}

test("balances show what each friend owes, per currency and converted", {
  skip: skipReason,
}, async () => withBalances(async (_sql, env, users) => {
  await saveDinner(env, users);

  const owner = await call(env, "owner", "GET", "/v2/balances?currency=USD");
  assert.equal(owner.status, 200);
  const friendRow = owner.body.friends.find((row: any) => row.userId === users.friend);
  assert.deepEqual(friendRow.balances, [{ currency: "EUR", amountMinor: 6025 }]);
  // 60.25 EUR at 0.85 EUR per USD = 70.88 USD (70.882… rounds half-even to 70.88).
  assert.deepEqual(friendRow.total, { currency: "USD", amountMinor: 7088, approximate: true });
  assert.deepEqual(owner.body.overall, { currency: "USD", owedToYouMinor: 7088, youOweMinor: 0, approximate: true });

  const friend = await call(env, "friend", "GET", "/v2/balances?currency=EUR");
  const ownerRow = friend.body.friends.find((row: any) => row.userId === users.owner);
  assert.deepEqual(ownerRow.balances, [{ currency: "EUR", amountMinor: -6025 }]);
  assert.deepEqual(ownerRow.total, { currency: "EUR", amountMinor: -6025, approximate: false });

  const stranger = await call(env, "stranger", "GET", `/v2/balances/${users.owner}`);
  assert.equal(stranger.status, 404);
}));

test("payments settle balances, never exceed them, and can be confirmed, undone or rejected", {
  skip: skipReason,
}, async () => withBalances(async (sql, env, users) => {
  await saveDinner(env, users);

  // The owner marks a partial cash payment from the friend as paid.
  const partial = await call(env, "owner", "POST", "/v2/payments", {
    friendUserId: users.friend, direction: "THEY_PAID", amountMinor: 2025, currency: "EUR", method: "CASH",
  });
  assert.equal(partial.status, 201);
  assert.equal(partial.body.payment.recordedByYou, true);

  const tooMuch = await call(env, "friend", "POST", "/v2/payments", {
    friendUserId: users.owner, direction: "YOU_PAID", amountMinor: 4001, currency: "EUR", method: "BANK_TRANSFER",
  });
  assert.equal(tooMuch.status, 409);
  assert.equal(tooMuch.body.error.code, "PAYMENT_EXCEEDS_BALANCE");

  // The friend confirms the owner's note; a confirmed payment cannot be undone.
  const confirmed = await call(env, "friend", "POST", `/v2/payments/${partial.body.payment.id}/confirm`);
  assert.equal(confirmed.status, 200);
  assert.equal(confirmed.body.payment.status, "CONFIRMED");
  const lateUndo = await call(env, "owner", "POST", `/v2/payments/${partial.body.payment.id}/undo`);
  assert.equal(lateUndo.status, 409);

  // The friend pays the rest by bank transfer; the owner says it never arrived.
  const rest = await call(env, "friend", "POST", "/v2/payments", {
    friendUserId: users.owner, direction: "YOU_PAID", amountMinor: 4000, currency: "EUR", method: "BANK_TRANSFER", displayCurrency: "USD",
  });
  assert.equal(rest.status, 201);
  assert.ok(rest.body.payment.display);
  let balances = await call(env, "owner", "GET", `/v2/balances/${users.friend}?currency=EUR`);
  assert.deepEqual(balances.body.balances, []);

  const ownerCannotUndo = await call(env, "owner", "POST", `/v2/payments/${rest.body.payment.id}/undo`);
  assert.equal(ownerCannotUndo.status, 403);
  const rejected = await call(env, "owner", "POST", `/v2/payments/${rest.body.payment.id}/not-received`);
  assert.equal(rejected.status, 200);
  balances = await call(env, "owner", "GET", `/v2/balances/${users.friend}?currency=EUR`);
  assert.deepEqual(balances.body.balances, [{ currency: "EUR", amountMinor: 4000 }]);

  // The ledger lists the expense and both payments, newest first.
  assert.deepEqual(balances.body.entries.map((entry: any) => entry.kind), ["PAYMENT", "PAYMENT", "EXPENSE"]);
  assert.equal(balances.body.entries[0].status, "NOT_RECEIVED");

  // Each note reaches only the other person in Activity.
  await projectActivityEvents(sql);
  const notes = await sql`
    SELECT event_type, audience_user_id::text FROM activity_events
    WHERE event_type LIKE 'PAYMENT%' ORDER BY projected_at, event_type
  `;
  const audiences = new Map(notes.map((row) => [String(row.event_type) + ":" + String(row.audience_user_id), true]));
  assert.ok(audiences.has(`PAYMENT_RECORDED:${users.friend}`));
  assert.ok(audiences.has(`PAYMENT_CONFIRMED:${users.owner}`));
  assert.ok(audiences.has(`PAYMENT_RECORDED:${users.owner}`));
  assert.ok(audiences.has(`PAYMENT_NOT_RECEIVED:${users.friend}`));

  // Strangers cannot record payments with someone who is not their friend.
  const stranger = await call(env, "stranger", "POST", "/v2/payments", {
    friendUserId: users.owner, direction: "YOU_PAID", amountMinor: 100, currency: "EUR", method: "CASH",
  });
  assert.equal(stranger.status, 404);
}));

test("contacts discovery is opt-in and matches only by keyed digest", {
  skip: skipReason,
}, async () => withBalances(async (sql, env, users) => {
  const hash = await emailHash("friend@example.com");
  let matches = await call(env, "owner", "POST", "/v2/contacts/matches", { emailHashes: [hash] });
  assert.deepEqual(matches.body.matches, []);

  const optIn = await call(env, "friend", "PUT", "/v2/settings/discoverability", { enabled: true }, "Friend@Example.com");
  assert.equal(optIn.status, 200);
  const stored = await sql`SELECT email_digest FROM contact_discovery`;
  assert.equal(stored.length, 1);
  assert.notEqual(String(stored[0].email_digest), hash);

  matches = await call(env, "owner", "POST", "/v2/contacts/matches", { emailHashes: [hash, "0".repeat(64)] });
  assert.deepEqual(matches.body.matches.map((m: any) => [m.userId, m.isFriend]), [[users.friend, true]]);

  const noEmail = await call(env, "stranger", "PUT", "/v2/settings/discoverability", { enabled: true });
  assert.equal(noEmail.status, 409);
  const invalid = await call(env, "owner", "POST", "/v2/contacts/matches", { emailHashes: ["person@example.com"] });
  assert.equal(invalid.status, 400);

  await call(env, "friend", "PUT", "/v2/settings/discoverability", { enabled: false });
  matches = await call(env, "owner", "POST", "/v2/contacts/matches", { emailHashes: [hash] });
  assert.deepEqual(matches.body.matches, []);
}));

test("push devices register per account and move with their token", {
  skip: skipReason,
}, async () => withBalances(async (sql, env) => {
  const deviceId = crypto.randomUUID();
  assert.equal((await call(env, "owner", "PUT", `/v2/push-devices/${deviceId}`, { fcmToken: "token-1" })).status, 200);
  assert.equal((await call(env, "friend", "PUT", `/v2/push-devices/${crypto.randomUUID()}`, { fcmToken: "token-1" })).status, 200);
  const rows = await sql`SELECT fcm_token FROM push_devices`;
  assert.equal(rows.length, 1);
  assert.equal((await call(env, "friend", "DELETE", `/v2/push-devices/${deviceId}`)).status, 200);
}));

test("money formats from integer minor units without floating point", () => {
  assert.equal(formatMinor(6025n, "EUR"), "€60.25");
  assert.equal(formatMinor(5n, "USD"), "$0.05");
  assert.equal(formatMinor(1000n, "JPY"), "¥1,000");
});

class FakeSender implements PushSender {
  sent: Array<{ token: string; message: PushMessage }> = [];
  constructor(private readonly results: Record<string, PushSendResult> = {}) {}
  async send(token: string, message: PushMessage): Promise<PushSendResult> {
    this.sent.push({ token, message });
    return this.results[token] ?? "SENT";
  }
}

test("reminders go only to a friend who owes you, at most once a day, by push", {
  skip: skipReason,
}, async () => withBalances(async (sql, env, users) => {
  // Nothing owed yet: no reminder.
  const early = await call(env, "owner", "POST", `/v2/balances/${users.friend}/reminders`);
  assert.equal(early.status, 409);
  assert.equal(early.body.error.code, "NOTHING_OWED");

  await saveDinner(env, users);
  // The friend owes the owner, so the friend can't remind the owner.
  const wrongWay = await call(env, "friend", "POST", `/v2/balances/${users.owner}/reminders`);
  assert.equal(wrongWay.status, 409);
  // Strangers can't be reminded.
  const stranger = await call(env, "owner", "POST", `/v2/balances/${users.stranger}/reminders`);
  assert.equal(stranger.status, 404);

  const sent = await call(env, "owner", "POST", `/v2/balances/${users.friend}/reminders`);
  assert.equal(sent.status, 201, JSON.stringify(sent.body));
  assert.ok(sent.body.reminder.nextReminderAt > sent.body.reminder.sentAt);

  const again = await call(env, "owner", "POST", `/v2/balances/${users.friend}/reminders`);
  assert.equal(again.status, 429);
  assert.equal(again.body.error.code, "REMINDER_TOO_SOON");

  const ledger = await call(env, "owner", "GET", `/v2/balances/${users.friend}?currency=EUR`);
  assert.equal(ledger.body.nextReminderAt, sent.body.reminder.nextReminderAt);
  const theirLedger = await call(env, "friend", "GET", `/v2/balances/${users.owner}?currency=EUR`);
  assert.equal(theirLedger.body.nextReminderAt, null);

  // The friend's device gets one push with what they owe now; Activity gets no reminder note.
  await sql`INSERT INTO push_devices (id, user_id, fcm_token) VALUES (${crypto.randomUUID()}::uuid, ${users.friend}::uuid, 'friend-token')`;
  const sender = new FakeSender();
  const summary = await deliverPendingPushes(sql, sender);
  assert.equal(summary.sent, 1);
  assert.equal(sender.sent[0].token, "friend-token");
  assert.equal(sender.sent[0].message.title, "Reminder from owner");
  assert.match(sender.sent[0].message.body, /You owe owner €60\.25/u);
  assert.equal(sender.sent[0].message.data.friendUserId, users.owner);
  // Claimed rows are never sent twice.
  assert.equal((await deliverPendingPushes(sql, sender)).claimed, 0);
  await projectActivityEvents(sql);
  const [{ count }] = await sql`SELECT count(*)::int AS count FROM activity_events WHERE event_type = 'PAYMENT_REMINDER'`;
  assert.equal(count, 0);
}));

test("payment pushes reflect the current status and forget unregistered devices", {
  skip: skipReason,
}, async () => withBalances(async (sql, env, users) => {
  await saveDinner(env, users);
  await sql`INSERT INTO push_devices (id, user_id, fcm_token) VALUES
    (${crypto.randomUUID()}::uuid, ${users.owner}::uuid, 'owner-phone'),
    (${crypto.randomUUID()}::uuid, ${users.owner}::uuid, 'owner-old-tablet')`;

  // The friend records paying the owner: the owner is asked to confirm.
  const paid = await call(env, "friend", "POST", "/v2/payments", {
    friendUserId: users.owner, direction: "YOU_PAID", amountMinor: 2000, currency: "EUR", method: "CASH",
  });
  assert.equal(paid.status, 201, JSON.stringify(paid.body));
  // A second payment is undone before delivery: nothing is sent for it.
  const undone = await call(env, "friend", "POST", "/v2/payments", {
    friendUserId: users.owner, direction: "YOU_PAID", amountMinor: 100, currency: "EUR", method: "BANK_TRANSFER",
  });
  await call(env, "friend", "POST", `/v2/payments/${undone.body.payment.id}/undo`);

  const sender = new FakeSender({ "owner-old-tablet": "UNREGISTERED" });
  const summary = await deliverPendingPushes(sql, sender);
  assert.equal(summary.claimed, 2);
  assert.equal(summary.skipped, 1);
  assert.equal(summary.sent, 1);
  assert.equal(summary.removedDevices, 1);
  assert.equal(sender.sent[0].message.title, "friend paid you €20.00");
  assert.equal(sender.sent[0].message.data.paymentId, paid.body.payment.id);
  const devices = await sql`SELECT fcm_token FROM push_devices WHERE user_id = ${users.owner}::uuid`;
  assert.deepEqual(devices.map((row: any) => row.fcm_token), ["owner-phone"]);

  // The owner says it never arrived: the friend hears about it.
  await sql`INSERT INTO push_devices (id, user_id, fcm_token) VALUES (${crypto.randomUUID()}::uuid, ${users.friend}::uuid, 'friend-phone')`;
  await call(env, "owner", "POST", `/v2/payments/${paid.body.payment.id}/not-received`);
  const next = new FakeSender();
  await deliverPendingPushes(sql, next);
  assert.equal(next.sent.length, 1);
  assert.equal(next.sent[0].token, "friend-phone");
  assert.equal(next.sent[0].message.title, "owner didn't receive €20.00");
}));
