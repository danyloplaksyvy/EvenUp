import {
  createGuestPasscodeMaterial,
  generateShareId,
  normalizeGuestPasscode,
  stripGuestAccess,
  validateExpensePayload,
} from "../index.js";
import {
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
import type { VerifiedIdentity, WorkerEnv } from "./types";
import { requireMembership } from "./groups";

const PARTICIPANT_SOURCES = new Set([
  "SELF",
  "FRIEND",
  "GROUP_MEMBER",
  "REGISTERED_GUEST",
  "SAVED_LOCAL_NAME",
  "MANUAL_GUEST",
]);

interface ParticipantSnapshot {
  id: string;
  linkedUserId: string | null;
  displayNameSnapshot: string;
  source: string;
  creationOrder: number;
}

export function isExpensePath(path: string): boolean {
  return path === "/v2/expenses" || /^\/v2\/expenses\/[0-9a-f-]{36}$/iu.test(path);
}

export async function handleExpenseRequest(
  request: Request,
  env: WorkerEnv,
  identity: VerifiedIdentity,
  requestId: string,
): Promise<Response> {
  let sql;
  try {
    requireFeature(env.ACCOUNT_FOUNDATION_ENABLED, "ACCOUNT_FOUNDATION_DISABLED");
    requireFeature(env.V2_EXPENSES_ENABLED, "V2_EXPENSES_DISABLED");
    const path = new URL(request.url).pathname;
    sql = database(env);
    const account = await requireActiveAccount(sql, identity);
    if (request.method === "GET" && /^\/v2\/expenses\/[0-9a-f-]{36}$/iu.test(path)) {
      const expenseId = path.split("/").at(-1)!;
      const [saved] = await sql`
        SELECT expense.id::text, expense.owner_user_id::text, expense.created_at, expense.payload
        FROM account_expenses expense
        -- A save returns legacy_expense_id; Activity links use id. Both open the same expense.
        WHERE (expense.id = ${expenseId}::uuid OR expense.legacy_expense_id = ${expenseId})
          AND expense.state = 'ACTIVE'
          AND (
            expense.owner_user_id = ${account.userId}::uuid OR EXISTS (
              SELECT 1 FROM expense_participants participant
              WHERE participant.expense_id = expense.id
                AND participant.linked_user_id = ${account.userId}::uuid
            ) OR (
              -- Everyone in a group sees its expenses, including the ones they are not part of.
              expense.group_id IS NOT NULL AND EXISTS (
                SELECT 1 FROM group_members member
                WHERE member.group_id = expense.group_id
                  AND member.user_id = ${account.userId}::uuid
                  AND member.left_at IS NULL
              )
            )
          )
        LIMIT 1
      `;
      if (!saved) throw new V2HttpError(404, "NOT_FOUND");
      return jsonResult({
        status: 200,
        body: {
          expenseId: String(saved.id),
          createdAt: new Date(saved.created_at).toISOString(),
          role: String(saved.owner_user_id) === account.userId ? "OWNER" : "PARTICIPANT",
          snapshot: safeExpenseSnapshot(saved.payload),
        },
      }, requestId);
    }
    if (request.method !== "POST" || path !== "/v2/expenses") {
      throw new V2HttpError(404, "NOT_FOUND");
    }
    const payload = await safeJson(request);
    const validation = validateAuthenticatedExpense(payload, account.userId);
    if (validation) throw new V2HttpError(400, "INVALID_EXPENSE_PAYLOAD", { reason: validation });

    const expense = payload as Record<string, any>;
    const participants = expense.participants as ParticipantSnapshot[];
    const groupId = typeof expense.groupId === "string" ? expense.groupId.toLowerCase() : null;
    const result = await sql.begin((tx) => runIdempotent(
      tx,
      request,
      account.userId,
      "EXPENSE_CREATE",
      expense,
      async () => {
        // Lock every linked social pair immediately before writing so an
        // unfriend/block race deterministically wins or loses as one transaction.
        for (const participant of participants) {
          if (participant.source === "FRIEND" && participant.linkedUserId) {
            await tx`SELECT setry_lock_social_pair(${account.userId}::uuid, ${participant.linkedUserId}::uuid)`;
          }
        }
        if (groupId) {
          await tx`SELECT id FROM groups WHERE id = ${groupId}::uuid FOR SHARE`;
          await requireMembership(tx, groupId, account.userId);
        }
        const invalidInTransaction = await ineligibleParticipantRefs(tx as any, account.userId, participants, groupId);
        if (invalidInTransaction.length) {
          throw new V2HttpError(409, "LINKED_PARTICIPANT_NOT_ELIGIBLE", {
            participantRefs: invalidInTransaction,
          });
        }

        const passcode = normalizeGuestPasscode(expense.guestAccess?.passcode);
        if (!passcode) throw new V2HttpError(400, "INVALID_EXPENSE_PAYLOAD", { reason: "guestAccess.passcode is required." });
        const passcodeMaterial = await createGuestPasscodeMaterial(passcode);
        const storedPayload = stripGuestAccess(expense);
        const shareId = generateShareId();
        const legacyExpenseId = crypto.randomUUID();
        const receipt = expense.receipt;
        const [created] = await tx`
          INSERT INTO account_expenses (
            owner_user_id, legacy_expense_id, share_id, title, payload,
            guest_passcode_hash, guest_passcode_salt, currency, total_minor,
            transaction_date, snapshot_schema_version, group_id
          ) VALUES (
            ${account.userId}::uuid, ${legacyExpenseId}, ${shareId}, ${expense.title.trim()},
            ${tx.json(storedPayload)}, ${passcodeMaterial.hash}, ${passcodeMaterial.salt},
            ${receipt.currency}, ${receipt.totalMinor}, ${receipt.transactionDate ?? null},
            ${expense.schemaVersion}, ${groupId}::uuid
          )
          RETURNING id::text, created_at
        `;
        const paidByParticipant = new Map<string, number>(
          expense.summary.participantSummaries.map((summary: any) => [summary.participantId, summary.paidMinor]),
        );
        const shareByParticipant = new Map<string, number>(
          expense.summary.participantSummaries.map((summary: any) => [summary.participantId, summary.shareMinor]),
        );
        for (const participant of participants) {
          await tx`
            INSERT INTO expense_participants (
              expense_id, participant_ref, linked_user_id, display_name_snapshot,
              source, creation_order, paid_minor, share_minor
            ) VALUES (
              ${String(created.id)}::uuid, ${participant.id}, ${participant.linkedUserId}::uuid,
              ${participant.displayNameSnapshot.trim()}, ${participant.source},
              ${participant.creationOrder}, ${paidByParticipant.get(participant.id) ?? 0},
              ${shareByParticipant.get(participant.id) ?? 0}
            )
          `;
        }
        if (groupId) await tx`UPDATE groups SET updated_at = now() WHERE id = ${groupId}::uuid`;
        await insertOutbox(tx, {
          actorUserId: account.userId,
          aggregateType: "EXPENSE",
          aggregateId: String(created.id),
          eventType: "EXPENSE_CREATED",
        });
        return {
          status: 201,
          body: {
            expenseId: legacyExpenseId,
            shareId,
            shareUrl: new URL(`/e/${shareId}`, env.PUBLIC_WEB_BASE_URL ?? "https://setry.app").toString(),
          },
        };
      },
    ));
    return jsonResult(result, requestId);
  } catch (error) {
    if (error instanceof V2HttpError) return problem(error, requestId);
    const databaseCode = typeof error === "object" && error && "code" in error ? String(error.code) : "";
    if (databaseCode === "23505") return problem(new V2HttpError(409, "SHARE_ID_CONFLICT"), requestId);
    console.error(JSON.stringify({
      event: "authenticated_expense_request_failed",
      requestId,
      route: "/v2/expenses",
      status: 500,
      code: "INTERNAL_ERROR",
    }));
    return problem(new V2HttpError(500, "INTERNAL_ERROR"), requestId);
  } finally {
    if (sql) await sql.end();
  }
}

function safeExpenseSnapshot(value: unknown): Record<string, unknown> {
  const snapshot = value && typeof value === "object" && !Array.isArray(value)
    ? { ...(value as Record<string, unknown>) }
    : typeof value === "string"
      ? JSON.parse(value) as Record<string, unknown>
      : {};
  delete snapshot.guestAccess;
  delete snapshot.guestPasscode;
  delete snapshot.passcode;
  delete snapshot.shareId;
  delete snapshot.shareUrl;
  return snapshot;
}

export function validateAuthenticatedExpense(payload: unknown, actorUserId: string): string | null {
  const legacyError = validateExpensePayload(payload);
  if (legacyError) return legacyError;
  const expense = payload as Record<string, any>;
  const receipt = expense.receipt;
  if (!/^[A-Z]{3}$/u.test(receipt.currency ?? "")) return "receipt.currency must be an uppercase ISO currency code.";
  if (!Number.isSafeInteger(receipt.totalMinor) || receipt.totalMinor <= 0) return "receipt.totalMinor must be a positive integer.";
  const groupId = expense.groupId;
  if (groupId !== undefined && groupId !== null && !isUuid(groupId)) return "groupId must be a UUID or null.";
  const inGroup = typeof groupId === "string";

  const participantIds = new Set<string>();
  const creationOrders = new Set<number>();
  const linkedUsers = new Set<string>();
  let selfCount = 0;
  for (const participant of expense.participants as any[]) {
    if (!participant || typeof participant.id !== "string" || !participant.id.trim()) return "Every participant requires a stable id.";
    if (participantIds.has(participant.id)) return "Participant ids must be unique.";
    participantIds.add(participant.id);
    if (typeof participant.displayNameSnapshot !== "string" || !participant.displayNameSnapshot.trim() || participant.displayNameSnapshot.trim().length > 120) {
      return "Every participant requires a displayNameSnapshot.";
    }
    if (!PARTICIPANT_SOURCES.has(participant.source)) return "Every participant requires a valid source.";
    if (!Number.isSafeInteger(participant.creationOrder) || participant.creationOrder < 0 || creationOrders.has(participant.creationOrder)) {
      return "Participant creationOrder values must be unique non-negative integers.";
    }
    creationOrders.add(participant.creationOrder);
    const linked = participant.linkedUserId;
    if (linked !== null && linked !== undefined && !isUuid(linked)) return "linkedUserId must be a UUID or null.";
    if (linked && linkedUsers.has(linked)) return "A linked account can appear only once.";
    if (linked) linkedUsers.add(linked);
    if (participant.source === "SELF") {
      selfCount += 1;
      if (linked !== actorUserId) return "SELF must link to the authenticated account.";
    } else if (participant.source === "FRIEND") {
      if (!linked || linked === actorUserId) return "FRIEND must link to a different account.";
    } else if (participant.source === "GROUP_MEMBER") {
      if (!inGroup) return "GROUP_MEMBER is allowed only in a group expense.";
      if (!linked || linked === actorUserId) return "GROUP_MEMBER must link to a different account.";
    } else if (linked !== null && linked !== undefined) {
      return "Guest participant sources cannot link to an account.";
    }
  }
  if (selfCount > 1) return "At most one SELF participant is allowed.";
  if (!normalizeGuestPasscode(expense.guestAccess?.passcode)) return "guestAccess.passcode is required and must be four letters.";

  const itemById = new Map<string, number>();
  for (const item of receipt.items ?? []) {
    if (typeof item?.id !== "string" || !Number.isSafeInteger(item.totalPriceMinor) || itemById.has(item.id)) return "Receipt items are invalid.";
    itemById.set(item.id, item.totalPriceMinor);
  }
  const feeById = new Map<string, number>();
  for (const fee of receipt.fees ?? []) {
    if (typeof fee?.id !== "string" || !Number.isSafeInteger(fee.amountMinor) || feeById.has(fee.id)) return "Receipt fees are invalid.";
    feeById.set(fee.id, fee.amountMinor);
  }
  const lineTotal = [...itemById.values(), ...feeById.values()].reduce((sum, amount) => sum + amount, 0);
  if (receipt.pricingMode !== "TOTAL_ONLY" && lineTotal !== receipt.totalMinor) return "Receipt item and fee totals must equal receipt.totalMinor.";
  const assignmentError = validateAllocationSet(expense.itemAssignments, "receiptItemId", itemById, participantIds);
  if (assignmentError) return assignmentError;
  const feeError = validateAllocationSet(expense.feeAllocations, "feeId", feeById, participantIds);
  if (feeError) return feeError;

  const summaries = expense.summary.participantSummaries;
  if (!Array.isArray(summaries) || summaries.length !== participantIds.size) return "summary must include every participant once.";
  const summarized = new Set<string>();
  let shareTotal = 0;
  let paidTotal = 0;
  let netTotal = 0;
  for (const summary of summaries) {
    if (!participantIds.has(summary?.participantId) || summarized.has(summary.participantId)) return "summary participant references are invalid.";
    summarized.add(summary.participantId);
    for (const field of ["shareMinor", "paidMinor", "netBalanceMinor"]) {
      if (!Number.isSafeInteger(summary[field])) return `summary.${field} must use integer minor units.`;
    }
    if (summary.shareMinor < 0 || summary.paidMinor < 0 || summary.netBalanceMinor !== summary.paidMinor - summary.shareMinor) {
      return "summary balances are inconsistent.";
    }
    shareTotal += summary.shareMinor;
    paidTotal += summary.paidMinor;
    netTotal += summary.netBalanceMinor;
  }
  if (shareTotal !== receipt.totalMinor || paidTotal !== receipt.totalMinor || netTotal !== 0) {
    return "summary totals must reconcile to the receipt total.";
  }
  const summaryTotal = expense.summary.totalMinor ?? expense.summary.receiptTotalMinor;
  if (summaryTotal !== receipt.totalMinor) return "summary total must equal receipt.totalMinor.";
  return null;
}

function validateAllocationSet(
  allocations: unknown,
  referenceKey: string,
  expected: Map<string, number>,
  participantIds: Set<string>,
): string | null {
  if (!Array.isArray(allocations) || allocations.length !== expected.size) return `Every ${referenceKey} requires one allocation.`;
  const allocated = new Set<string>();
  for (const allocation of allocations as any[]) {
    const reference = allocation?.[referenceKey];
    if (!expected.has(reference) || allocated.has(reference) || !Array.isArray(allocation.shares)) return `Invalid ${referenceKey} allocation.`;
    allocated.add(reference);
    const participants = new Set<string>();
    let total = 0;
    for (const share of allocation.shares) {
      if (!participantIds.has(share?.participantId) || participants.has(share.participantId) || !Number.isSafeInteger(share.amountMinor)) {
        return `Invalid ${referenceKey} share.`;
      }
      participants.add(share.participantId);
      total += share.amountMinor;
    }
    if (total !== expected.get(reference)) return `${referenceKey} shares must sum to their source amount.`;
  }
  return null;
}

async function ineligibleParticipantRefs(
  sql: any,
  actorUserId: string,
  participants: ParticipantSnapshot[],
  groupId: string | null,
): Promise<string[]> {
  const invalid = new Set<string>();
  if (groupId) {
    // In a group expense every linked person must be an active member who has not blocked, or been
    // blocked by, the person saving it.
    const linked = participants.filter((participant) => participant.source !== "SELF" && participant.linkedUserId);
    if (linked.length) {
      const rows = await sql`
        SELECT candidate.id::text
        FROM unnest(${linked.map((participant) => participant.linkedUserId as string)}::uuid[]) AS candidate(id)
        JOIN users u ON u.id = candidate.id AND u.status = 'ACTIVE'
        JOIN group_members m ON m.group_id = ${groupId}::uuid AND m.user_id = candidate.id AND m.left_at IS NULL
        WHERE NOT EXISTS (
          SELECT 1 FROM blocked_users b
          WHERE (b.blocker_id = ${actorUserId}::uuid AND b.blocked_id = candidate.id)
             OR (b.blocker_id = candidate.id AND b.blocked_id = ${actorUserId}::uuid)
        )
      `;
      const members = new Set(rows.map((row: any) => String(row.id)));
      for (const participant of linked) {
        if (!members.has(participant.linkedUserId as string)) invalid.add(participant.id);
      }
    }
  }
  const friends = participants.filter((participant) => participant.source === "FRIEND" && participant.linkedUserId);
  if (!friends.length) return [...invalid];
  const linkedUserIds = friends.map((participant) => participant.linkedUserId as string);
  const rows = await sql`
    SELECT candidate.id::text
    FROM unnest(${linkedUserIds}::uuid[]) AS candidate(id)
    JOIN users u ON u.id = candidate.id AND u.status = 'ACTIVE'
    JOIN friendships f
      ON f.user_low_id = LEAST(${actorUserId}::uuid, candidate.id)
     AND f.user_high_id = GREATEST(${actorUserId}::uuid, candidate.id)
    WHERE NOT EXISTS (
      SELECT 1 FROM blocked_users b
      WHERE (b.blocker_id = ${actorUserId}::uuid AND b.blocked_id = candidate.id)
         OR (b.blocker_id = candidate.id AND b.blocked_id = ${actorUserId}::uuid)
    )
  `;
  const eligible = new Set(rows.map((row: any) => String(row.id)));
  for (const participant of friends) {
    if (!eligible.has(participant.linkedUserId as string)) invalid.add(participant.id);
  }
  return [...invalid];
}

function isUuid(value: unknown): value is string {
  return typeof value === "string" && /^[0-9a-f]{8}-[0-9a-f]{4}-[1-5][0-9a-f]{3}-[89ab][0-9a-f]{3}-[0-9a-f]{12}$/iu.test(value);
}
