import type { Sql } from "postgres";
import { convertedTotal, isCurrencyCode } from "./money";
import {
  dateOnly,
  database,
  insertOutbox,
  jsonResult,
  problem,
  requireActiveAccount,
  requireFeature,
  runIdempotent,
  safeJson,
  V2HttpError,
} from "./platform";
import type { ActiveAccount, ServiceResult } from "./platform";
import type { VerifiedIdentity, WorkerEnv } from "./types";
import { latestRates } from "./balances";

// Redesign v2 Phase 4: groups. Balances inside a group are per pair and never simplified; they
// come from the group's expenses and the payments recorded in the group.

const UUID = "[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}";
const UUID_PATTERN = new RegExp(`^${UUID}$`, "iu");
const GROUP_PATH = new RegExp(`^/v2/groups/(${UUID})$`, "iu");
const GROUP_MEMBERS_PATH = new RegExp(`^/v2/groups/(${UUID})/members$`, "iu");
const GROUP_LEAVE_PATH = new RegExp(`^/v2/groups/(${UUID})/leave$`, "iu");
export const GROUP_KINDS = ["TRIP", "FLAT", "DINNER", "GIFT", "OTHER"] as const;
const MAX_NAME_LENGTH = 60;
const MAX_MEMBERS = 50;
const EXPENSE_LIMIT = 200;

export function isGroupsPath(path: string): boolean {
  return path === "/v2/groups" || GROUP_PATH.test(path) || GROUP_MEMBERS_PATH.test(path) || GROUP_LEAVE_PATH.test(path);
}

interface Context {
  sql: Sql;
  account: ActiveAccount;
}

export async function handleGroupsRequest(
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
    const context: Context = { sql, account };
    const url = new URL(request.url);
    const path = url.pathname;
    let result: ServiceResult;
    let match: RegExpExecArray | null;

    if (request.method === "GET" && path === "/v2/groups") {
      result = await listGroups(context, displayCurrency(url));
    } else if (request.method === "POST" && path === "/v2/groups") {
      result = await createGroup(context, request, displayCurrency(url));
    } else if (request.method === "GET" && (match = GROUP_PATH.exec(path))) {
      result = await groupDetail(context, match[1].toLowerCase(), displayCurrency(url));
    } else if (request.method === "POST" && (match = GROUP_MEMBERS_PATH.exec(path))) {
      result = await addMembers(context, request, match[1].toLowerCase(), displayCurrency(url));
    } else if (request.method === "POST" && (match = GROUP_LEAVE_PATH.exec(path))) {
      result = await leaveGroup(context, request, match[1].toLowerCase());
    } else {
      throw new V2HttpError(404, "NOT_FOUND");
    }
    return jsonResult(result, requestId);
  } catch (error) {
    if (error instanceof V2HttpError) return problem(error, requestId);
    if (databaseCode(error) === "23514") {
      return problem(new V2HttpError(409, "GROUP_MEMBER_NOT_ELIGIBLE"), requestId);
    }
    console.error(JSON.stringify({ event: "groups_request_failed", requestId, status: 500, code: "INTERNAL_ERROR" }));
    return problem(new V2HttpError(500, "INTERNAL_ERROR"), requestId);
  } finally {
    if (sql) await sql.end();
  }
}

// ---------------------------------------------------------------------------------------------
// Pure balance rules (unit-tested)

/** One debt inside a group: the debtor owes the creditor this amount in this currency. */
export interface GroupDebt {
  debtorId: string;
  creditorId: string;
  currency: string;
  amountMinor: bigint;
}

/**
 * Nets debts per pair and currency without simplifying across people: what A owes B and what B
 * owes A cancel out, but A's debt to B is never moved onto C. Zero results are dropped; the order
 * is stable (currency, then debtor, then creditor).
 */
export function netGroupDebts(entries: GroupDebt[]): GroupDebt[] {
  const byPair = new Map<string, bigint>();
  for (const entry of entries) {
    if (entry.debtorId === entry.creditorId || entry.amountMinor === 0n) continue;
    const [low, high] = entry.debtorId < entry.creditorId
      ? [entry.debtorId, entry.creditorId]
      : [entry.creditorId, entry.debtorId];
    const key = `${entry.currency}|${low}|${high}`;
    // Positive: low owes high.
    const signed = entry.debtorId === low ? entry.amountMinor : -entry.amountMinor;
    byPair.set(key, (byPair.get(key) ?? 0n) + signed);
  }
  const debts: GroupDebt[] = [];
  for (const [key, amount] of byPair) {
    if (amount === 0n) continue;
    const [currency, low, high] = key.split("|");
    debts.push(amount > 0n
      ? { debtorId: low, creditorId: high, currency, amountMinor: amount }
      : { debtorId: high, creditorId: low, currency, amountMinor: -amount });
  }
  return debts.sort((a, b) =>
    a.currency.localeCompare(b.currency) || a.debtorId.localeCompare(b.debtorId) || a.creditorId.localeCompare(b.creditorId));
}

/** Per other member and currency: positive means they owe the user. */
export function balancesFor(userId: string, debts: GroupDebt[]): Map<string, Map<string, bigint>> {
  const result = new Map<string, Map<string, bigint>>();
  for (const debt of debts) {
    let other: string;
    let amount: bigint;
    if (debt.creditorId === userId) {
      other = debt.debtorId;
      amount = debt.amountMinor;
    } else if (debt.debtorId === userId) {
      other = debt.creditorId;
      amount = -debt.amountMinor;
    } else {
      continue;
    }
    const perCurrency = result.get(other) ?? new Map<string, bigint>();
    perCurrency.set(debt.currency, (perCurrency.get(debt.currency) ?? 0n) + amount);
    result.set(other, perCurrency);
  }
  return result;
}

/** The user's position in one expense, as Figma shows it: "you lent", "you owe", "not involved". */
export function expenseInvolvement(
  userId: string,
  payerId: string | null,
  shares: Array<{ userId: string | null; shareMinor: bigint }>,
): { kind: "LENT" | "BORROWED" | "NOT_INVOLVED"; amountMinor: bigint } {
  if (payerId === userId) {
    const lent = shares
      .filter((share) => share.userId !== userId)
      .reduce((sum, share) => sum + share.shareMinor, 0n);
    return lent > 0n ? { kind: "LENT", amountMinor: lent } : { kind: "NOT_INVOLVED", amountMinor: 0n };
  }
  const mine = shares.find((share) => share.userId === userId)?.shareMinor ?? 0n;
  return mine > 0n && payerId ? { kind: "BORROWED", amountMinor: mine } : { kind: "NOT_INVOLVED", amountMinor: 0n };
}

// ---------------------------------------------------------------------------------------------
// Queries

export async function requireMembership(sql: Sql | any, groupId: string, userId: string): Promise<any> {
  const [group] = await sql`
    SELECT g.id::text, g.name, g.kind, g.created_at, g.updated_at
    FROM groups g
    JOIN group_members m ON m.group_id = g.id AND m.user_id = ${userId}::uuid AND m.left_at IS NULL
    WHERE g.id = ${groupId}::uuid AND g.state = 'ACTIVE'
  `;
  // Not a member and no such group look the same.
  if (!group) throw new V2HttpError(404, "GROUP_NOT_FOUND");
  return group;
}

/** Debts in the given groups from their expenses and the payments recorded in them. */
export async function groupDebts(sql: Sql | any, groupIds: string[]): Promise<Map<string, GroupDebt[]>> {
  const result = new Map<string, GroupDebt[]>();
  if (!groupIds.length) return result;
  const rows = await sql`
    SELECT group_id::text, debtor_id::text, creditor_id::text, currency, amount::text
    FROM (
      SELECT e.group_id, other.linked_user_id AS debtor_id, payer.linked_user_id AS creditor_id,
             e.currency::text AS currency, other.share_minor AS amount
      FROM account_expenses e
      JOIN expense_participants payer
        ON payer.expense_id = e.id AND payer.paid_minor > 0 AND payer.linked_user_id IS NOT NULL
      JOIN expense_participants other
        ON other.expense_id = e.id AND other.linked_user_id IS NOT NULL
       AND other.linked_user_id <> payer.linked_user_id AND other.share_minor > 0
      WHERE e.group_id = ANY(${groupIds}::uuid[]) AND e.state = 'ACTIVE'
      UNION ALL
      -- A payment from A to B settles A's debt: it counts as B owing A.
      SELECT p.group_id, p.to_user_id, p.from_user_id, p.currency::text, p.amount_minor
      FROM payments p
      WHERE p.group_id = ANY(${groupIds}::uuid[]) AND p.status IN ('RECORDED', 'CONFIRMED')
    ) entries
  `;
  const raw = new Map<string, GroupDebt[]>();
  for (const row of rows as any[]) {
    const list = raw.get(String(row.group_id)) ?? [];
    list.push({
      debtorId: String(row.debtor_id),
      creditorId: String(row.creditor_id),
      currency: String(row.currency),
      amountMinor: BigInt(row.amount),
    });
    raw.set(String(row.group_id), list);
  }
  for (const id of groupIds) result.set(id, netGroupDebts(raw.get(id) ?? []));
  return result;
}

async function members(sql: Sql | any, groupId: string, userId: string): Promise<any[]> {
  return sql`
    SELECT u.id::text AS user_id, p.display_name, p.username,
           p.avatar_object_key IS NOT NULL AS avatar_available, p.character_key,
           EXISTS (
             SELECT 1 FROM friendships f
             WHERE f.user_low_id = LEAST(${userId}::uuid, u.id)
               AND f.user_high_id = GREATEST(${userId}::uuid, u.id)
           ) AS is_friend
    FROM group_members m
    JOIN users u ON u.id = m.user_id AND u.status = 'ACTIVE'
    JOIN profiles p ON p.user_id = u.id
    WHERE m.group_id = ${groupId}::uuid AND m.left_at IS NULL
    ORDER BY (u.id = ${userId}::uuid) DESC, m.joined_at, u.id
  `;
}

function totalsFor(
  userId: string,
  debts: GroupDebt[],
): Array<{ currency: string; amountMinor: bigint }> {
  const perCurrency = new Map<string, bigint>();
  for (const amounts of balancesFor(userId, debts).values()) {
    for (const [currency, amount] of amounts) perCurrency.set(currency, (perCurrency.get(currency) ?? 0n) + amount);
  }
  return [...perCurrency].map(([currency, amountMinor]) => ({ currency, amountMinor }));
}

// ---------------------------------------------------------------------------------------------
// Routes

async function listGroups(context: Context, currency: string): Promise<ServiceResult> {
  const { sql, account } = context;
  const groups = await sql`
    SELECT g.id::text, g.name, g.kind, g.created_at,
           (SELECT count(*)::int FROM group_members all_members
            JOIN users member_user ON member_user.id = all_members.user_id AND member_user.status = 'ACTIVE'
            WHERE all_members.group_id = g.id AND all_members.left_at IS NULL) AS member_count,
           GREATEST(
             g.updated_at,
             (SELECT max(e.created_at) FROM account_expenses e WHERE e.group_id = g.id AND e.state = 'ACTIVE'),
             (SELECT max(p.updated_at) FROM payments p WHERE p.group_id = g.id)
           ) AS updated_at
    FROM groups g
    JOIN group_members m ON m.group_id = g.id AND m.user_id = ${account.userId}::uuid AND m.left_at IS NULL
    WHERE g.state = 'ACTIVE'
    ORDER BY updated_at DESC, g.id
  `;
  const ids = (groups as any[]).map((group) => String(group.id));
  const [debts, { rates, rateDate }] = await Promise.all([groupDebts(sql, ids), latestRates(sql)]);
  let owedToYou = 0n;
  let youOwe = 0n;
  let complete = true;
  let approximate = false;
  const rendered = (groups as any[]).map((group) => {
    const amounts = totalsFor(account.userId, debts.get(String(group.id)) ?? []);
    const total = convertedTotal(amounts, currency, rates);
    if (total) {
      if (total.amountMinor > 0n) owedToYou += total.amountMinor;
      if (total.amountMinor < 0n) youOwe -= total.amountMinor;
      approximate ||= total.approximate;
    } else {
      complete = false;
    }
    return {
      id: String(group.id),
      name: String(group.name),
      kind: String(group.kind),
      memberCount: Number(group.member_count),
      updatedAt: new Date(group.updated_at).toISOString(),
      balances: renderAmounts(amounts),
      total: total ? renderMoney(currency, total.amountMinor, total.approximate) : null,
    };
  });
  return {
    status: 200,
    body: {
      displayCurrency: currency,
      rateDate,
      groups: rendered,
      overall: complete ? {
        currency,
        owedToYouMinor: toSafeNumber(owedToYou),
        youOweMinor: toSafeNumber(youOwe),
        approximate,
      } : null,
    },
  };
}

async function groupDetail(context: Context, groupId: string, currency: string): Promise<ServiceResult> {
  const { sql, account } = context;
  const group = await requireMembership(sql, groupId, account.userId);
  const [memberRows, debts, { rates, rateDate }, expenses, spent] = await Promise.all([
    members(sql, groupId, account.userId),
    groupDebts(sql, [groupId]).then((map) => map.get(groupId) ?? []),
    latestRates(sql),
    sql`
      SELECT e.id::text, e.title, e.currency::text, e.total_minor::text, e.transaction_date::text, e.created_at,
             payer.linked_user_id::text AS payer_id, payer.display_name_snapshot AS payer_name,
             COALESCE(json_agg(json_build_object('userId', share.linked_user_id, 'shareMinor', share.share_minor::text))
               FILTER (WHERE share.id IS NOT NULL), '[]') AS shares
      FROM account_expenses e
      LEFT JOIN LATERAL (
        SELECT linked_user_id, display_name_snapshot FROM expense_participants
        WHERE expense_id = e.id AND paid_minor > 0
        ORDER BY paid_minor DESC, creation_order LIMIT 1
      ) payer ON true
      LEFT JOIN expense_participants share ON share.expense_id = e.id AND share.share_minor > 0
      WHERE e.group_id = ${groupId}::uuid AND e.state = 'ACTIVE'
      GROUP BY e.id, payer.linked_user_id, payer.display_name_snapshot
      ORDER BY e.created_at DESC, e.id DESC
      LIMIT ${EXPENSE_LIMIT}
    `,
    sql`
      SELECT currency::text, sum(total_minor)::text AS amount
      FROM account_expenses WHERE group_id = ${groupId}::uuid AND state = 'ACTIVE'
      GROUP BY currency
    `,
  ]);
  const names = new Map((memberRows as any[]).map((row) => [String(row.user_id), String(row.display_name)]));
  const mine = balancesFor(account.userId, debts);
  const yourAmounts = totalsFor(account.userId, debts);
  const yourTotal = convertedTotal(yourAmounts, currency, rates);
  return {
    status: 200,
    body: {
      displayCurrency: currency,
      rateDate,
      group: {
        id: String(group.id),
        name: String(group.name),
        kind: String(group.kind),
        createdAt: new Date(group.created_at).toISOString(),
        spent: (spent as any[]).map((row) => ({ currency: String(row.currency), amountMinor: Number(row.amount) })),
        members: (memberRows as any[]).map((row) => ({
          userId: String(row.user_id),
          displayName: String(row.display_name),
          username: String(row.username),
          avatarAvailable: Boolean(row.avatar_available),
          character: row.character_key ? String(row.character_key) : null,
          isYou: String(row.user_id) === account.userId,
          isFriend: Boolean(row.is_friend),
        })),
      },
      yourBalances: renderAmounts(yourAmounts),
      yourTotal: yourTotal ? renderMoney(currency, yourTotal.amountMinor, yourTotal.approximate) : null,
      // With each other member: positive means they owe you.
      withMembers: [...mine].map(([userId, amounts]) => {
        const list = [...amounts].map(([code, amountMinor]) => ({ currency: code, amountMinor }));
        const total = convertedTotal(list, currency, rates);
        return {
          userId,
          displayName: names.get(userId) ?? null,
          balances: renderAmounts(list),
          total: total ? renderMoney(currency, total.amountMinor, total.approximate) : null,
        };
      }).filter((row) => row.balances.length > 0),
      betweenOthers: debts
        .filter((debt) => debt.debtorId !== account.userId && debt.creditorId !== account.userId)
        .map((debt) => ({
          debtorUserId: debt.debtorId,
          debtorName: names.get(debt.debtorId) ?? null,
          creditorUserId: debt.creditorId,
          creditorName: names.get(debt.creditorId) ?? null,
          currency: debt.currency,
          amountMinor: toSafeNumber(debt.amountMinor),
        })),
      expenses: (expenses as any[]).map((row) => {
        const shares = (Array.isArray(row.shares) ? row.shares : JSON.parse(String(row.shares)))
          .map((share: any) => ({ userId: share.userId ? String(share.userId) : null, shareMinor: BigInt(share.shareMinor) }));
        const payerId = row.payer_id ? String(row.payer_id) : null;
        const involvement = expenseInvolvement(account.userId, payerId, shares);
        return {
          id: String(row.id),
          title: String(row.title),
          date: dateOnly(row.transaction_date),
          occurredAt: new Date(row.created_at).toISOString(),
          currency: String(row.currency),
          totalMinor: Number(row.total_minor),
          paidBy: {
            userId: payerId,
            displayName: row.payer_name ? String(row.payer_name) : null,
            isYou: payerId === account.userId,
          },
          you: { kind: involvement.kind, amountMinor: toSafeNumber(involvement.amountMinor) },
        };
      }),
    },
  };
}

async function createGroup(context: Context, request: Request, currency: string): Promise<ServiceResult> {
  const body = objectBody(await safeJson(request));
  const name = typeof body.name === "string" ? body.name.trim() : "";
  const kind = body.kind;
  const memberIds = Array.isArray(body.memberUserIds) ? body.memberUserIds : null;
  if (!name || name.length > MAX_NAME_LENGTH || !GROUP_KINDS.includes(kind as any) || !memberIds ||
      memberIds.length > MAX_MEMBERS - 1 ||
      memberIds.some((id) => typeof id !== "string" || !UUID_PATTERN.test(id))) {
    throw new V2HttpError(400, "INVALID_INPUT");
  }
  const { sql, account } = context;
  const others = [...new Set((memberIds as string[]).map((id) => id.toLowerCase()))]
    .filter((id) => id !== account.userId);
  const validated = { name, kind, memberUserIds: others };
  const created = await sql.begin(async (tx: any) => runIdempotent(tx, request, account.userId, "group.create", validated, async () => {
    const [group] = await tx`
      INSERT INTO groups (name, kind, created_by_user_id)
      VALUES (${name}, ${kind as string}, ${account.userId}::uuid)
      RETURNING id::text
    `;
    const groupId = String(group.id);
    await tx`
      INSERT INTO group_members (group_id, user_id, added_by_user_id)
      VALUES (${groupId}::uuid, ${account.userId}::uuid, ${account.userId}::uuid)
    `;
    await insertMembers(tx, groupId, account.userId, others);
    return { status: 201, body: { groupId } };
  }));
  const groupId = String(created.body.groupId);
  const detail = await groupDetail(context, groupId, currency);
  return { status: created.status, body: detail.body };
}

async function addMembers(context: Context, request: Request, groupId: string, currency: string): Promise<ServiceResult> {
  const body = objectBody(await safeJson(request));
  const ids = Array.isArray(body.userIds) ? body.userIds : null;
  if (!ids || ids.length === 0 || ids.length > MAX_MEMBERS ||
      ids.some((id) => typeof id !== "string" || !UUID_PATTERN.test(id))) {
    throw new V2HttpError(400, "INVALID_INPUT");
  }
  const { sql, account } = context;
  const userIds = [...new Set((ids as string[]).map((id) => id.toLowerCase()))].filter((id) => id !== account.userId);
  await sql.begin(async (tx: any) => runIdempotent(tx, request, account.userId, "group.members.add", { groupId, userIds }, async () => {
    await tx`SELECT id FROM groups WHERE id = ${groupId}::uuid FOR UPDATE`;
    await requireMembership(tx, groupId, account.userId);
    const [{ count }] = await tx`
      SELECT count(*)::int AS count FROM group_members WHERE group_id = ${groupId}::uuid AND left_at IS NULL
    `;
    if (Number(count) + userIds.length > MAX_MEMBERS) throw new V2HttpError(409, "GROUP_FULL");
    await insertMembers(tx, groupId, account.userId, userIds);
    await tx`UPDATE groups SET updated_at = now() WHERE id = ${groupId}::uuid`;
    return { status: 200, body: { groupId } };
  }));
  return groupDetail(context, groupId, currency);
}

/** Adds (or adds back) people; the database refuses anyone who is not the adder's friend. */
async function insertMembers(tx: any, groupId: string, adderId: string, userIds: string[]): Promise<void> {
  for (const userId of userIds) {
    const [row] = await tx`
      INSERT INTO group_members (group_id, user_id, added_by_user_id)
      VALUES (${groupId}::uuid, ${userId}::uuid, ${adderId}::uuid)
      ON CONFLICT (group_id, user_id) DO UPDATE
        SET left_at = NULL, added_by_user_id = EXCLUDED.added_by_user_id, joined_at = now()
        WHERE group_members.left_at IS NOT NULL
      RETURNING user_id::text
    `;
    if (!row) continue; // Already a member.
    await insertOutbox(tx, {
      actorUserId: adderId,
      aggregateType: "GROUP",
      aggregateId: groupId,
      eventType: "GROUP_MEMBER_ADDED",
      payload: { audienceUserId: userId },
    });
  }
}

async function leaveGroup(context: Context, request: Request, groupId: string): Promise<ServiceResult> {
  const { sql, account } = context;
  return sql.begin(async (tx: any) => runIdempotent(tx, request, account.userId, "group.leave", { groupId }, async () => {
    await tx`SELECT id FROM groups WHERE id = ${groupId}::uuid FOR UPDATE`;
    await requireMembership(tx, groupId, account.userId);
    const debts = (await groupDebts(tx, [groupId])).get(groupId) ?? [];
    if (debts.some((debt) => debt.debtorId === account.userId || debt.creditorId === account.userId)) {
      throw new V2HttpError(409, "GROUP_BALANCE_NOT_SETTLED");
    }
    await tx`
      UPDATE group_members SET left_at = now()
      WHERE group_id = ${groupId}::uuid AND user_id = ${account.userId}::uuid
    `;
    const [{ remaining }] = await tx`
      SELECT count(*)::int AS remaining FROM group_members WHERE group_id = ${groupId}::uuid AND left_at IS NULL
    `;
    if (Number(remaining) === 0) {
      await tx`UPDATE groups SET state = 'DELETED', deleted_at = now(), updated_at = now() WHERE id = ${groupId}::uuid`;
    } else {
      await tx`UPDATE groups SET updated_at = now() WHERE id = ${groupId}::uuid`;
    }
    return { status: 200, body: { left: true, groupDeleted: Number(remaining) === 0 } };
  }));
}

// ---------------------------------------------------------------------------------------------

function renderAmounts(amounts: Array<{ currency: string; amountMinor: bigint }>) {
  return amounts
    .filter((amount) => amount.amountMinor !== 0n)
    .sort((a, b) => a.currency.localeCompare(b.currency))
    .map((amount) => ({ currency: amount.currency, amountMinor: toSafeNumber(amount.amountMinor) }));
}

function renderMoney(currency: string, amountMinor: bigint, approximate: boolean) {
  return { currency, amountMinor: toSafeNumber(amountMinor), approximate };
}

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

function databaseCode(error: unknown): string {
  return typeof error === "object" && error && "code" in error ? String((error as any).code) : "";
}
