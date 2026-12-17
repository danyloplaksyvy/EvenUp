import type { Sql } from "postgres";
import { ensureNotBlocked, lockPair } from "../friends/policies";
import { convertedTotal, crossRateScaled, isCurrencyCode, RATE_SCALE } from "./money";
import {
  dateOnly,
  configuredLimit,
  database,
  enforceRateLimit,
  insertOutbox,
  jsonResult,
  problem,
  requireActiveAccount,
  requireFeature,
  runIdempotent,
  safeJson,
  sha256Hex,
  V2HttpError,
} from "./platform";
import type { ServiceResult, ActiveAccount } from "./platform";
import type { VerifiedIdentity, WorkerEnv } from "./types";
import { groupDebts, requireMembership } from "./groups";

// Redesign v2 Phase 3: balances between friends, recorded payments, contacts discovery, and push
// devices. No money moves through Setry; payments record what happened outside the app.

const UUID = "[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}";
const FRIEND_BALANCE_PATH = new RegExp(`^/v2/balances/(${UUID})$`, "iu");
const PAYMENT_ACTION_PATH = new RegExp(`^/v2/payments/(${UUID})/(undo|confirm|not-received)$`, "iu");
const PUSH_DEVICE_PATH = new RegExp(`^/v2/push-devices/(${UUID})$`, "iu");
const REMINDER_PATH = new RegExp(`^/v2/balances/(${UUID})/reminders$`, "iu");
/** At most one reminder per sender and friend in this window. */
const REMINDER_INTERVAL_HOURS = 24;
const MAX_CONTACT_HASHES = 1000;
const LEDGER_LIMIT = 200;

export function isBalancesPath(path: string): boolean {
  return path === "/v2/balances" ||
    FRIEND_BALANCE_PATH.test(path) ||
    REMINDER_PATH.test(path) ||
    path === "/v2/payments" ||
    PAYMENT_ACTION_PATH.test(path) ||
    path === "/v2/contacts/matches" ||
    path === "/v2/settings/discoverability" ||
    PUSH_DEVICE_PATH.test(path);
}

interface Context {
  sql: Sql;
  account: ActiveAccount;
  env: WorkerEnv;
  identity: VerifiedIdentity;
}

export async function handleBalancesRequest(
  request: Request,
  env: WorkerEnv,
  identity: VerifiedIdentity,
  requestId: string,
): Promise<Response> {
  let sql: Sql | undefined;
  try {
    requireFeature(env.ACCOUNT_FOUNDATION_ENABLED, "ACCOUNT_FOUNDATION_DISABLED");
    requireFeature(env.FRIENDS_ENABLED, "FRIENDS_DISABLED");
    requireFeature(env.V2_EXPENSES_ENABLED, "V2_EXPENSES_DISABLED");
    sql = database(env);
    const account = await requireActiveAccount(sql, identity);
    const context: Context = { sql, account, env, identity };
    const url = new URL(request.url);
    const path = url.pathname;
    let result: ServiceResult;
    let match: RegExpExecArray | null;

    if (request.method === "GET" && path === "/v2/balances") {
      result = await listBalances(context, displayCurrency(url));
    } else if (request.method === "GET" && (match = FRIEND_BALANCE_PATH.exec(path))) {
      result = await friendLedger(context, match[1].toLowerCase(), displayCurrency(url));
    } else if (request.method === "POST" && (match = REMINDER_PATH.exec(path))) {
      result = await sendReminder(context, request, match[1].toLowerCase());
    } else if (request.method === "POST" && path === "/v2/payments") {
      result = await recordPayment(context, request);
    } else if (request.method === "POST" && (match = PAYMENT_ACTION_PATH.exec(path))) {
      result = await changePayment(context, request, match[1].toLowerCase(), match[2] as PaymentAction);
    } else if (request.method === "GET" && path === "/v2/settings/discoverability") {
      result = await readDiscoverability(context);
    } else if (request.method === "PUT" && path === "/v2/settings/discoverability") {
      result = await updateDiscoverability(context, request);
    } else if (request.method === "POST" && path === "/v2/contacts/matches") {
      result = await matchContacts(context, request);
    } else if (request.method === "PUT" && (match = PUSH_DEVICE_PATH.exec(path))) {
      result = await registerPushDevice(context, request, match[1].toLowerCase());
    } else if (request.method === "DELETE" && (match = PUSH_DEVICE_PATH.exec(path))) {
      result = await removePushDevice(context, match[1].toLowerCase());
    } else {
      throw new V2HttpError(404, "NOT_FOUND");
    }
    return jsonResult(result, requestId);
  } catch (error) {
    if (error instanceof V2HttpError) return problem(error, requestId);
    console.error(JSON.stringify({ event: "balances_request_failed", requestId, status: 500, code: "INTERNAL_ERROR" }));
    return problem(new V2HttpError(500, "INTERNAL_ERROR"), requestId);
  } finally {
    if (sql) await sql.end();
  }
}

// ---------------------------------------------------------------------------------------------
// Balances

/** Per friend and currency: positive means the friend owes the account. */
export async function balanceRows(
  sql: Sql | any,
  userId: string,
  friendId: string | null = null,
): Promise<Array<{ friendId: string; currency: string; amountMinor: bigint }>> {
  const rows = await sql`
    SELECT friend_id::text AS friend_id, currency, SUM(amount)::text AS amount_minor
    FROM (
      SELECT other.linked_user_id AS friend_id, e.currency::text AS currency, other.share_minor AS amount
      FROM account_expenses e
      JOIN expense_participants payer
        ON payer.expense_id = e.id AND payer.paid_minor > 0 AND payer.linked_user_id = ${userId}::uuid
      JOIN expense_participants other
        ON other.expense_id = e.id AND other.linked_user_id IS NOT NULL
       AND other.linked_user_id <> ${userId}::uuid AND other.share_minor > 0
      WHERE e.state = 'ACTIVE'
      UNION ALL
      SELECT payer.linked_user_id, e.currency::text, -mine.share_minor
      FROM account_expenses e
      JOIN expense_participants mine
        ON mine.expense_id = e.id AND mine.linked_user_id = ${userId}::uuid AND mine.share_minor > 0
      JOIN expense_participants payer
        ON payer.expense_id = e.id AND payer.paid_minor > 0 AND payer.linked_user_id IS NOT NULL
       AND payer.linked_user_id <> ${userId}::uuid
      WHERE e.state = 'ACTIVE'
      UNION ALL
      SELECT CASE WHEN p.to_user_id = ${userId}::uuid THEN p.from_user_id ELSE p.to_user_id END,
             p.currency::text,
             CASE WHEN p.to_user_id = ${userId}::uuid THEN -p.amount_minor ELSE p.amount_minor END
      FROM payments p
      WHERE (p.from_user_id = ${userId}::uuid OR p.to_user_id = ${userId}::uuid)
        AND p.status IN ('RECORDED', 'CONFIRMED')
    ) entries
    WHERE ${friendId}::uuid IS NULL OR friend_id = ${friendId}::uuid
    GROUP BY friend_id, currency
  `;
  return rows.map((row: any) => ({
    friendId: String(row.friend_id),
    currency: String(row.currency),
    amountMinor: BigInt(row.amount_minor),
  }));
}

export async function latestRates(sql: Sql | any): Promise<{ rates: Map<string, bigint>; rateDate: string | null }> {
  const rows = await sql`
    SELECT DISTINCT ON (quote_currency) quote_currency::text, rate_scaled::text, rate_date::text
    FROM exchange_rates
    WHERE base_currency = 'USD'
    ORDER BY quote_currency, rate_date DESC
  `;
  const rates = new Map<string, bigint>();
  let rateDate: string | null = null;
  for (const row of rows as any[]) {
    rates.set(String(row.quote_currency), BigInt(row.rate_scaled));
    if (!rateDate || String(row.rate_date) > rateDate) rateDate = String(row.rate_date);
  }
  return { rates, rateDate };
}

async function activeFriends(sql: Sql | any, userId: string): Promise<any[]> {
  return sql`
    SELECT friend.id::text AS user_id, profile.display_name, profile.username,
           profile.avatar_object_key IS NOT NULL AS avatar_available, profile.character_key,
           (
             SELECT e.title FROM account_expenses e
             JOIN expense_participants mine ON mine.expense_id = e.id AND mine.linked_user_id = ${userId}::uuid
             JOIN expense_participants theirs ON theirs.expense_id = e.id AND theirs.linked_user_id = friend.id
             WHERE e.state = 'ACTIVE'
             ORDER BY e.created_at DESC LIMIT 1
           ) AS last_expense_title
    FROM friendships f
    JOIN users friend ON friend.id = CASE WHEN f.user_low_id = ${userId}::uuid THEN f.user_high_id ELSE f.user_low_id END
    JOIN profiles profile ON profile.user_id = friend.id
    WHERE (f.user_low_id = ${userId}::uuid OR f.user_high_id = ${userId}::uuid)
      AND friend.status = 'ACTIVE'
      AND NOT EXISTS (
        SELECT 1 FROM blocked_users b
        WHERE (b.blocker_id = ${userId}::uuid AND b.blocked_id = friend.id)
           OR (b.blocker_id = friend.id AND b.blocked_id = ${userId}::uuid)
      )
    ORDER BY lower(profile.display_name), friend.id
  `;
}

function renderAmounts(amounts: Array<{ currency: string; amountMinor: bigint }>) {
  return amounts
    .filter((amount) => amount.amountMinor !== 0n)
    .sort((a, b) => a.currency.localeCompare(b.currency))
    .map((amount) => ({ currency: amount.currency, amountMinor: toSafeNumber(amount.amountMinor) }));
}

function renderTotal(
  amounts: Array<{ currency: string; amountMinor: bigint }>,
  currency: string,
  rates: Map<string, bigint>,
) {
  const total = convertedTotal(amounts, currency, rates);
  return total ? { currency, amountMinor: toSafeNumber(total.amountMinor), approximate: total.approximate } : null;
}

async function listBalances(context: Context, currency: string): Promise<ServiceResult> {
  const { sql, account } = context;
  const [friends, rows, { rates, rateDate }] = await Promise.all([
    activeFriends(sql, account.userId),
    balanceRows(sql, account.userId),
    latestRates(sql),
  ]);
  const byFriend = new Map<string, Array<{ currency: string; amountMinor: bigint }>>();
  for (const row of rows) {
    const list = byFriend.get(row.friendId) ?? [];
    list.push(row);
    byFriend.set(row.friendId, list);
  }
  let owedToYou = 0n;
  let youOwe = 0n;
  let complete = true;
  let approximate = false;
  const rendered = friends.map((friend: any) => {
    const amounts = byFriend.get(String(friend.user_id)) ?? [];
    const total = convertedTotal(amounts, currency, rates);
    if (total) {
      if (total.amountMinor > 0n) owedToYou += total.amountMinor;
      if (total.amountMinor < 0n) youOwe -= total.amountMinor;
      approximate ||= total.approximate;
    } else {
      complete = false;
    }
    return {
      userId: String(friend.user_id),
      displayName: String(friend.display_name),
      username: String(friend.username),
      avatarAvailable: Boolean(friend.avatar_available),
      character: friend.character_key ? String(friend.character_key) : null,
      lastExpenseTitle: friend.last_expense_title ? String(friend.last_expense_title) : null,
      balances: renderAmounts(amounts),
      total: total ? { currency, amountMinor: toSafeNumber(total.amountMinor), approximate: total.approximate } : null,
    };
  });
  return {
    status: 200,
    body: {
      displayCurrency: currency,
      rateDate,
      friends: rendered,
      overall: complete
        ? { currency, owedToYouMinor: toSafeNumber(owedToYou), youOweMinor: toSafeNumber(youOwe), approximate }
        : null,
    },
  };
}

async function requireFriend(sql: Sql | any, userId: string, friendId: string): Promise<any> {
  if (userId === friendId) throw new V2HttpError(404, "RELATIONSHIP_NOT_FOUND");
  await ensureNotBlocked(sql, userId, friendId);
  const [friend] = await sql`
    SELECT u.id::text AS user_id, p.display_name, p.username, p.avatar_object_key IS NOT NULL AS avatar_available, p.character_key
    FROM friendships f
    JOIN users u ON u.id = ${friendId}::uuid AND u.status = 'ACTIVE'
    JOIN profiles p ON p.user_id = u.id
    WHERE f.user_low_id = LEAST(${userId}::uuid, ${friendId}::uuid)
      AND f.user_high_id = GREATEST(${userId}::uuid, ${friendId}::uuid)
  `;
  if (!friend) throw new V2HttpError(404, "RELATIONSHIP_NOT_FOUND");
  return friend;
}

async function friendLedger(context: Context, friendId: string, currency: string): Promise<ServiceResult> {
  const { sql, account } = context;
  const friend = await requireFriend(sql, account.userId, friendId);
  const [amounts, { rates, rateDate }, expenses, payments] = await Promise.all([
    balanceRows(sql, account.userId, friendId),
    latestRates(sql),
    sql`
      SELECT e.id::text, e.title, e.currency::text, e.transaction_date::text, e.created_at,
             CASE WHEN payer.linked_user_id = ${account.userId}::uuid THEN theirs.share_minor
                  ELSE -mine.share_minor END AS amount_minor
      FROM account_expenses e
      JOIN expense_participants mine ON mine.expense_id = e.id AND mine.linked_user_id = ${account.userId}::uuid
      JOIN expense_participants theirs ON theirs.expense_id = e.id AND theirs.linked_user_id = ${friendId}::uuid
      JOIN expense_participants payer ON payer.expense_id = e.id AND payer.paid_minor > 0
      WHERE e.state = 'ACTIVE'
        AND payer.linked_user_id IN (${account.userId}::uuid, ${friendId}::uuid)
        AND ((payer.linked_user_id = ${account.userId}::uuid AND theirs.share_minor > 0)
          OR (payer.linked_user_id = ${friendId}::uuid AND mine.share_minor > 0))
      ORDER BY e.created_at DESC, e.id DESC
      LIMIT ${LEDGER_LIMIT}
    `,
    sql`
      SELECT id::text, from_user_id::text, recorded_by_user_id::text, amount_minor::text, currency::text,
             method, status, display_currency::text, display_rate_scaled::text, created_at, resolved_at
      FROM payments
      WHERE pair_low_id = LEAST(${account.userId}::uuid, ${friendId}::uuid)
        AND pair_high_id = GREATEST(${account.userId}::uuid, ${friendId}::uuid)
      ORDER BY created_at DESC, id DESC
      LIMIT ${LEDGER_LIMIT}
    `,
  ]);
  const entries = [
    ...(expenses as any[]).map((row) => ({
      kind: "EXPENSE",
      id: String(row.id),
      title: String(row.title),
      date: dateOnly(row.transaction_date),
      occurredAt: new Date(row.created_at).toISOString(),
      currency: String(row.currency),
      amountMinor: Number(row.amount_minor),
    })),
    ...(payments as any[]).map((row) => renderPayment(row, account.userId)),
  ].sort((a, b) => (a.occurredAt < b.occurredAt ? 1 : a.occurredAt > b.occurredAt ? -1 : 0));

  return {
    status: 200,
    body: {
      friend: {
        userId: String(friend.user_id),
        displayName: String(friend.display_name),
        username: String(friend.username),
        avatarAvailable: Boolean(friend.avatar_available),
        character: friend.character_key ? String(friend.character_key) : null,
      },
      displayCurrency: currency,
      rateDate,
      balances: renderAmounts(amounts),
      total: renderTotal(amounts, currency, rates),
      nextReminderAt: await nextReminderAt(sql, account.userId, friendId),
      entries,
    },
  };
}

function renderPayment(row: any, userId: string) {
  return {
    kind: "PAYMENT",
    id: String(row.id),
    direction: String(row.from_user_id) === userId ? "YOU_PAID" : "THEY_PAID",
    recordedByYou: String(row.recorded_by_user_id) === userId,
    amountMinor: Number(row.amount_minor),
    currency: String(row.currency),
    method: String(row.method),
    status: String(row.status),
    occurredAt: new Date(row.created_at).toISOString(),
    display: row.display_currency
      ? { currency: String(row.display_currency), rateScaled: String(row.display_rate_scaled) }
      : null,
  };
}

// ---------------------------------------------------------------------------------------------
// Payments

type PaymentAction = "undo" | "confirm" | "not-received";

async function recordPayment(context: Context, request: Request): Promise<ServiceResult> {
  const body = objectBody(await safeJson(request));
  const friendUserId = typeof body.friendUserId === "string" ? body.friendUserId.toLowerCase() : "";
  const direction = body.direction;
  const amount = body.amountMinor;
  const currency = body.currency;
  const method = body.method;
  const shown = body.displayCurrency ?? null;
  const groupId = body.groupId === undefined || body.groupId === null
    ? null
    : typeof body.groupId === "string" ? body.groupId.toLowerCase() : "";
  if (!new RegExp(`^${UUID}$`, "iu").test(friendUserId) ||
      (groupId !== null && !new RegExp(`^${UUID}$`, "iu").test(groupId)) ||
      (direction !== "YOU_PAID" && direction !== "THEY_PAID") ||
      typeof amount !== "number" || !Number.isSafeInteger(amount) || amount <= 0 ||
      !isCurrencyCode(currency) ||
      (method !== "CASH" && method !== "BANK_TRANSFER") ||
      (shown !== null && !isCurrencyCode(shown))) {
    throw new V2HttpError(400, "INVALID_INPUT");
  }
  const { sql, account } = context;
  const validated = { friendUserId, direction, amountMinor: amount, currency, method, displayCurrency: shown, groupId };
  return sql.begin(async (tx: any) => runIdempotent(tx, request, account.userId, "payment.record", validated, async () => {
    await lockPair(tx, account.userId, friendUserId);
    let owedToYou: bigint;
    if (groupId) {
      // In a group the other person may not be a friend; both must be members, and the limit is
      // what is owed between the two of them in that group.
      await ensureNotBlocked(tx, account.userId, friendUserId);
      await requireMembership(tx, groupId, account.userId);
      try {
        await requireMembership(tx, groupId, friendUserId);
      } catch {
        throw new V2HttpError(404, "RELATIONSHIP_NOT_FOUND");
      }
      const debts = (await groupDebts(tx, [groupId])).get(groupId) ?? [];
      owedToYou = debts
        .filter((debt) => debt.currency === currency)
        .reduce((sum, debt) =>
          debt.creditorId === account.userId && debt.debtorId === friendUserId ? sum + debt.amountMinor
            : debt.debtorId === account.userId && debt.creditorId === friendUserId ? sum - debt.amountMinor
              : sum, 0n);
    } else {
      await requireFriend(tx, account.userId, friendUserId);
      // Settle up never records more than is owed in that currency, in that direction.
      const [row] = await balanceRows(tx, account.userId, friendUserId).then((rows) => rows.filter((r) => r.currency === currency));
      owedToYou = row?.amountMinor ?? 0n;
    }
    const owed = direction === "YOU_PAID" ? -owedToYou : owedToYou;
    if (BigInt(amount) > owed) throw new V2HttpError(409, "PAYMENT_EXCEEDS_BALANCE");

    let displayRate: bigint | null = null;
    if (shown && shown !== currency) {
      const { rates } = await latestRates(tx);
      const from = currency === "USD" ? RATE_SCALE : rates.get(currency);
      const to = shown === "USD" ? RATE_SCALE : rates.get(shown);
      if (from && to) displayRate = crossRateScaled(from, to);
    }
    const fromUser = direction === "YOU_PAID" ? account.userId : friendUserId;
    const toUser = direction === "YOU_PAID" ? friendUserId : account.userId;
    const [payment] = await tx`
      INSERT INTO payments (
        from_user_id, to_user_id, recorded_by_user_id, amount_minor, currency, method,
        display_currency, display_rate_scaled, group_id
      ) VALUES (
        ${fromUser}::uuid, ${toUser}::uuid, ${account.userId}::uuid, ${amount}, ${currency}, ${method},
        ${displayRate ? shown : null}, ${displayRate ? displayRate.toString() : null}, ${groupId}::uuid
      )
      RETURNING id::text, from_user_id::text, recorded_by_user_id::text, amount_minor::text, currency::text,
                method, status, display_currency::text, display_rate_scaled::text, created_at, resolved_at
    `;
    await insertOutbox(tx, {
      actorUserId: account.userId,
      aggregateType: "PAYMENT",
      aggregateId: String(payment.id),
      eventType: "PAYMENT_RECORDED",
      payload: { audienceUserId: friendUserId },
    });
    return { status: 201, body: { payment: renderPayment(payment, account.userId) } };
  }));
}

async function changePayment(
  context: Context,
  request: Request,
  paymentId: string,
  action: PaymentAction,
): Promise<ServiceResult> {
  const { sql, account } = context;
  return sql.begin(async (tx: any) => runIdempotent(tx, request, account.userId, `payment.${action}`, { paymentId }, async () => {
    const [payment] = await tx`
      SELECT id::text, from_user_id::text, to_user_id::text, recorded_by_user_id::text, status
      FROM payments WHERE id = ${paymentId}::uuid FOR UPDATE
    `;
    const involved = payment && [payment.from_user_id, payment.to_user_id].includes(account.userId);
    if (!involved) throw new V2HttpError(404, "PAYMENT_NOT_FOUND");
    const other = payment.from_user_id === account.userId ? payment.to_user_id : payment.from_user_id;
    await ensureNotBlocked(tx, account.userId, other);
    if (payment.status !== "RECORDED") throw new V2HttpError(409, "PAYMENT_ALREADY_RESOLVED");
    const recordedByYou = payment.recorded_by_user_id === account.userId;
    // The recorder can undo; the other person can confirm; only the receiver can say "Not received".
    const allowed = action === "undo" ? recordedByYou
      : action === "confirm" ? !recordedByYou
      : !recordedByYou && payment.to_user_id === account.userId;
    if (!allowed) throw new V2HttpError(403, "PAYMENT_ACTION_NOT_ALLOWED");
    const status = action === "undo" ? "UNDONE" : action === "confirm" ? "CONFIRMED" : "NOT_RECEIVED";
    const eventType = action === "undo" ? "PAYMENT_UNDONE" : action === "confirm" ? "PAYMENT_CONFIRMED" : "PAYMENT_NOT_RECEIVED";
    const [updated] = await tx`
      UPDATE payments SET status = ${status} WHERE id = ${paymentId}::uuid
      RETURNING id::text, from_user_id::text, recorded_by_user_id::text, amount_minor::text, currency::text,
                method, status, display_currency::text, display_rate_scaled::text, created_at, resolved_at
    `;
    await insertOutbox(tx, {
      actorUserId: account.userId,
      aggregateType: "PAYMENT",
      aggregateId: paymentId,
      eventType,
      payload: { audienceUserId: other },
    });
    return { status: 200, body: { payment: renderPayment(updated, account.userId) } };
  }));
}

// ---------------------------------------------------------------------------------------------
// Reminders: a push to a friend who owes you. Never automatic, never by email or SMS.

/** When the next reminder to this friend may be sent, or null when it may be sent now. */
async function nextReminderAt(sql: Sql | any, userId: string, friendId: string): Promise<string | null> {
  const [last] = await sql`
    SELECT created_at + make_interval(hours => ${REMINDER_INTERVAL_HOURS}) AS next_at
    FROM payment_reminders
    WHERE from_user_id = ${userId}::uuid AND to_user_id = ${friendId}::uuid
      AND created_at > now() - make_interval(hours => ${REMINDER_INTERVAL_HOURS})
    ORDER BY created_at DESC
    LIMIT 1
  `;
  return last ? new Date(last.next_at).toISOString() : null;
}

async function sendReminder(context: Context, request: Request, friendId: string): Promise<ServiceResult> {
  const { sql, account } = context;
  return sql.begin(async (tx: any) => runIdempotent(tx, request, account.userId, "payment.remind", { friendId }, async () => {
    await lockPair(tx, account.userId, friendId);
    await requireFriend(tx, account.userId, friendId);
    const owed = (await balanceRows(tx, account.userId, friendId)).some((row) => row.amountMinor > 0n);
    if (!owed) throw new V2HttpError(409, "NOTHING_OWED");
    if (await nextReminderAt(tx, account.userId, friendId)) throw new V2HttpError(429, "REMINDER_TOO_SOON");
    const [reminder] = await tx`
      INSERT INTO payment_reminders (from_user_id, to_user_id)
      VALUES (${account.userId}::uuid, ${friendId}::uuid)
      RETURNING id::text, created_at
    `;
    await insertOutbox(tx, {
      actorUserId: account.userId,
      aggregateType: "REMINDER",
      aggregateId: String(reminder.id),
      eventType: "PAYMENT_REMINDER",
      payload: { audienceUserId: friendId },
    });
    const sentAt = new Date(reminder.created_at);
    return {
      status: 201,
      body: {
        reminder: {
          sentAt: sentAt.toISOString(),
          nextReminderAt: new Date(sentAt.getTime() + REMINDER_INTERVAL_HOURS * 3_600_000).toISOString(),
        },
      },
    };
  }));
}

// ---------------------------------------------------------------------------------------------
// Contacts discovery (opt-in, keyed digests only)

/** Normalized email digest the app also computes: SHA-256 of the trimmed, lowercased email. */
export async function emailHash(email: string): Promise<string> {
  return sha256Hex(email.trim().toLowerCase());
}

/** Keyed digest stored and compared on the server; the key is a Worker secret. */
export async function discoveryDigest(key: string, clientHash: string): Promise<string> {
  const cryptoKey = await crypto.subtle.importKey(
    "raw",
    new TextEncoder().encode(key),
    { name: "HMAC", hash: "SHA-256" },
    false,
    ["sign"],
  );
  const signature = await crypto.subtle.sign("HMAC", cryptoKey, new TextEncoder().encode(clientHash));
  return [...new Uint8Array(signature)].map((byte) => byte.toString(16).padStart(2, "0")).join("");
}

async function readDiscoverability(context: Context): Promise<ServiceResult> {
  const [row] = await context.sql`SELECT 1 FROM contact_discovery WHERE user_id = ${context.account.userId}::uuid`;
  return { status: 200, body: { enabled: Boolean(row) } };
}

async function updateDiscoverability(context: Context, request: Request): Promise<ServiceResult> {
  const body = objectBody(await safeJson(request));
  if (typeof body.enabled !== "boolean") throw new V2HttpError(400, "INVALID_INPUT");
  const { sql, account, env, identity } = context;
  if (!body.enabled) {
    await sql`DELETE FROM contact_discovery WHERE user_id = ${account.userId}::uuid`;
    return { status: 200, body: { enabled: false } };
  }
  if (!env.CONTACT_DISCOVERY_KEY) throw new V2HttpError(503, "CONTACT_DISCOVERY_UNAVAILABLE");
  if (!identity.verifiedEmail) throw new V2HttpError(409, "VERIFIED_EMAIL_REQUIRED");
  const digest = await discoveryDigest(env.CONTACT_DISCOVERY_KEY, await emailHash(identity.verifiedEmail));
  await sql`
    INSERT INTO contact_discovery (user_id, email_digest) VALUES (${account.userId}::uuid, ${digest})
    ON CONFLICT (user_id) DO UPDATE SET email_digest = EXCLUDED.email_digest
  `;
  return { status: 200, body: { enabled: true } };
}

async function matchContacts(context: Context, request: Request): Promise<ServiceResult> {
  const { sql, account, env } = context;
  if (!env.CONTACT_DISCOVERY_KEY) throw new V2HttpError(503, "CONTACT_DISCOVERY_UNAVAILABLE");
  const body = objectBody(await safeJson(request));
  const hashes = body.emailHashes;
  if (!Array.isArray(hashes) || hashes.length === 0 || hashes.length > MAX_CONTACT_HASHES ||
      hashes.some((hash) => typeof hash !== "string" || !/^[0-9a-f]{64}$/u.test(hash))) {
    throw new V2HttpError(400, "INVALID_INPUT");
  }
  await enforceRateLimit(sql, account.userId, "contacts.match", configuredLimit(env.CONTACT_MATCHES_PER_DAY, 10, 100), "day");
  const key = env.CONTACT_DISCOVERY_KEY;
  // Compared in memory only; the submitted hashes are never stored or logged.
  const digests = await Promise.all([...new Set(hashes as string[])].map((hash) => discoveryDigest(key, hash)));
  const rows = await sql`
    SELECT u.id::text AS user_id, p.display_name, p.username, p.avatar_object_key IS NOT NULL AS avatar_available, p.character_key,
           EXISTS (
             SELECT 1 FROM friendships f
             WHERE f.user_low_id = LEAST(${account.userId}::uuid, u.id)
               AND f.user_high_id = GREATEST(${account.userId}::uuid, u.id)
           ) AS is_friend
    FROM contact_discovery d
    JOIN users u ON u.id = d.user_id AND u.status = 'ACTIVE'
    JOIN profiles p ON p.user_id = u.id
    WHERE d.email_digest = ANY(${digests})
      AND u.id <> ${account.userId}::uuid
      AND NOT EXISTS (
        SELECT 1 FROM blocked_users b
        WHERE (b.blocker_id = ${account.userId}::uuid AND b.blocked_id = u.id)
           OR (b.blocker_id = u.id AND b.blocked_id = ${account.userId}::uuid)
      )
    ORDER BY lower(p.display_name), u.id
  `;
  return {
    status: 200,
    body: {
      matches: (rows as any[]).map((row) => ({
        userId: String(row.user_id),
        displayName: String(row.display_name),
        username: String(row.username),
        avatarAvailable: Boolean(row.avatar_available),
        character: row.character_key ? String(row.character_key) : null,
        isFriend: Boolean(row.is_friend),
      })),
    },
  };
}

// ---------------------------------------------------------------------------------------------
// Push devices

async function registerPushDevice(context: Context, request: Request, deviceId: string): Promise<ServiceResult> {
  const body = objectBody(await safeJson(request));
  const token = body.fcmToken;
  if (typeof token !== "string" || token.length < 1 || token.length > 4096) throw new V2HttpError(400, "INVALID_INPUT");
  const { sql, account } = context;
  await sql.begin(async (tx: any) => {
    // A token moves with the device: a new owner replaces the old registration.
    await tx`DELETE FROM push_devices WHERE fcm_token = ${token} AND id <> ${deviceId}::uuid`;
    const [existing] = await tx`SELECT user_id::text FROM push_devices WHERE id = ${deviceId}::uuid FOR UPDATE`;
    if (existing && existing.user_id !== account.userId) {
      await tx`DELETE FROM push_devices WHERE id = ${deviceId}::uuid`;
    }
    await tx`
      INSERT INTO push_devices (id, user_id, fcm_token)
      VALUES (${deviceId}::uuid, ${account.userId}::uuid, ${token})
      ON CONFLICT (id) DO UPDATE SET fcm_token = EXCLUDED.fcm_token, last_seen_at = now()
    `;
  });
  return { status: 200, body: { registered: true } };
}

async function removePushDevice(context: Context, deviceId: string): Promise<ServiceResult> {
  await context.sql`
    DELETE FROM push_devices WHERE id = ${deviceId}::uuid AND user_id = ${context.account.userId}::uuid
  `;
  return { status: 200, body: { registered: false } };
}

// ---------------------------------------------------------------------------------------------

function displayCurrency(url: URL): string {
  const value = url.searchParams.get("currency");
  if (value === null) return "USD";
  if (!isCurrencyCode(value)) throw new V2HttpError(400, "INVALID_INPUT");
  return value;
}

function objectBody(value: unknown): Record<string, unknown> {
  if (!value || typeof value !== "object" || Array.isArray(value)) throw new V2HttpError(400, "INVALID_INPUT");
  return value as Record<string, unknown>;
}

function toSafeNumber(value: bigint): number {
  const result = Number(value);
  if (!Number.isSafeInteger(result)) throw new V2HttpError(500, "INTERNAL_ERROR");
  return result;
}

