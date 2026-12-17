import type { Sql } from "postgres";
import {
  dateOnly,
  database,
  decodeCursor,
  encodeCursor,
  json,
  pageSize,
  problem,
  requireActiveAccount,
  requireFeature,
  runIdempotent,
  safeJson,
  V2HttpError,
} from "./platform";
import type { VerifiedIdentity, WorkerEnv } from "./types";
import { expenseInvolvement } from "./groups";

const PAYMENT_TYPES = new Set([
  "PAYMENT_RECORDED",
  "PAYMENT_CONFIRMED",
  "PAYMENT_UNDONE",
  "PAYMENT_NOT_RECEIVED",
]);

const ACTIVITY_TYPES = new Set([
  "EXPENSE_CREATED",
  "FRIEND_REQUEST_CREATED",
  "FRIENDSHIP_CREATED",
  "GROUP_MEMBER_ADDED",
  ...PAYMENT_TYPES,
]);

export function isActivityPath(path: string): boolean {
  return path === "/v2/activity" || path === "/v2/activity/seen";
}

export async function handleActivityRequest(
  request: Request,
  env: WorkerEnv,
  identity: VerifiedIdentity,
  requestId: string,
): Promise<Response> {
  let sql: Sql | undefined;
  try {
    requireFeature(env.ACCOUNT_FOUNDATION_ENABLED, "ACCOUNT_FOUNDATION_DISABLED");
    requireFeature(env.ACTIVITY_ENABLED, "ACTIVITY_DISABLED");
    sql = database(env);
    const account = await requireActiveAccount(sql, identity);
    const path = new URL(request.url).pathname;

    if (request.method === "GET" && path === "/v2/activity") {
      // Reads never project: mutations project right after they commit (waitUntil) and the
      // cron retries, so the feed read stays a single indexed query.
      return json(await readFeed(sql, account.userId, new URL(request.url)), 200, requestId);
    }

    if (request.method === "POST" && path === "/v2/activity/seen") {
      const payload = await safeJson(request);
      if (!payload || typeof payload !== "object" || typeof (payload as any).cursor !== "string") {
        throw new V2HttpError(400, "INVALID_INPUT");
      }
      const cursor = parseActivityCursor((payload as any).cursor);
      const result = await sql.begin((tx) => runIdempotent(
        tx,
        request,
        account.userId,
        "ACTIVITY_MARK_SEEN",
        { cursor: (payload as any).cursor },
        async () => {
          const [visibleCursor] = await tx`
            SELECT 1 FROM activity_events
            WHERE id = ${cursor.id}::uuid
              AND audience_user_id = ${account.userId}::uuid
              AND projected_at = ${cursor.projectedAt}::timestamptz
          `;
          if (!visibleCursor) throw new V2HttpError(400, "INVALID_CURSOR");
          await tx`
            INSERT INTO activity_feed_state (user_id, seen_projected_at, seen_event_id, updated_at)
            VALUES (${account.userId}::uuid, ${cursor.projectedAt}::timestamptz, ${cursor.id}::uuid, now())
            ON CONFLICT (user_id) DO UPDATE
            SET seen_projected_at = EXCLUDED.seen_projected_at,
                seen_event_id = EXCLUDED.seen_event_id,
                updated_at = now()
            WHERE activity_feed_state.seen_projected_at IS NULL
               OR (activity_feed_state.seen_projected_at, activity_feed_state.seen_event_id)
                  < (EXCLUDED.seen_projected_at, EXCLUDED.seen_event_id)
          `;
          return { status: 204, body: {} };
        },
      ));
      return result.status === 204 ? new Response(null, { status: 204, headers: { "X-Request-Id": requestId } })
        : json(result.body, result.status, requestId);
    }

    throw new V2HttpError(404, "NOT_FOUND");
  } catch (error) {
    if (error instanceof V2HttpError) return problem(error, requestId);
    console.error(JSON.stringify({ event: "activity_request_failed", requestId, code: "INTERNAL_ERROR" }));
    return problem(new V2HttpError(500, "INTERNAL_ERROR"), requestId);
  } finally {
    if (sql) await sql.end();
  }
}

async function readFeed(sql: Sql, userId: string, url: URL): Promise<Record<string, unknown>> {
  const limit = pageSize(url);
  const cursor = url.searchParams.get("cursor")
    ? parseActivityCursor(url.searchParams.get("cursor")!)
    : null;
  const rows = cursor
    ? await sql`
        SELECT ae.id::text, ae.event_type, ae.aggregate_id::text, ae.occurred_at, ae.projected_at,
               ae.actor_user_id::text, actor.display_name AS actor_display_name,
               actor.avatar_object_key AS actor_avatar_object_key, actor.character_key AS actor_character_key, actor_user.status AS actor_status,
               expense.title AS expense_title, expense.total_minor, expense.currency,
               expense.transaction_date, expense.state AS expense_state,
               request.status AS request_status, request.expires_at AS request_expires_at,
               ae.audience_user_id::text AS audience_user_id,
               payment.amount_minor::text AS payment_amount_minor, payment.currency::text AS payment_currency,
               payment.method AS payment_method, payment.status AS payment_status,
               payment.from_user_id::text AS payment_from_user_id,
               payment.recorded_by_user_id::text AS payment_recorded_by_user_id,
               grp.name AS group_name,
               (grp.state = 'ACTIVE' AND EXISTS (
                 SELECT 1 FROM group_members member
                 WHERE member.group_id = grp.id AND member.user_id = ae.audience_user_id AND member.left_at IS NULL
               )) AS group_member,
               EXISTS (
                 SELECT 1 FROM friendships friendship
                 WHERE friendship.user_low_id = LEAST(ae.audience_user_id, ae.actor_user_id)
                   AND friendship.user_high_id = GREATEST(ae.audience_user_id, ae.actor_user_id)
               ) AS friendship_active,
               EXISTS (
                 SELECT 1 FROM blocked_users block
                 WHERE (block.blocker_id = ae.audience_user_id AND block.blocked_id = ae.actor_user_id)
                    OR (block.blocker_id = ae.actor_user_id AND block.blocked_id = ae.audience_user_id)
               ) AS actor_blocked
        FROM activity_events ae
        LEFT JOIN users actor_user ON actor_user.id = ae.actor_user_id
        LEFT JOIN profiles actor ON actor.user_id = ae.actor_user_id
        LEFT JOIN account_expenses expense ON expense.id = ae.aggregate_id AND ae.event_type = 'EXPENSE_CREATED'
        LEFT JOIN friend_requests request ON request.id = ae.aggregate_id AND ae.event_type = 'FRIEND_REQUEST_RECEIVED'
        LEFT JOIN payments payment ON payment.id = ae.aggregate_id AND ae.event_type LIKE 'PAYMENT\_%'
        LEFT JOIN groups grp ON grp.id = ae.aggregate_id AND ae.event_type = 'GROUP_MEMBER_ADDED'
        WHERE ae.audience_user_id = ${userId}::uuid
          AND (ae.projected_at, ae.id) < (${cursor.projectedAt}::timestamptz, ${cursor.id}::uuid)
        ORDER BY ae.projected_at DESC, ae.id DESC
        LIMIT ${limit + 1}
      `
    : await sql`
        SELECT ae.id::text, ae.event_type, ae.aggregate_id::text, ae.occurred_at, ae.projected_at,
               ae.actor_user_id::text, actor.display_name AS actor_display_name,
               actor.avatar_object_key AS actor_avatar_object_key, actor.character_key AS actor_character_key, actor_user.status AS actor_status,
               expense.title AS expense_title, expense.total_minor, expense.currency,
               expense.transaction_date, expense.state AS expense_state,
               request.status AS request_status, request.expires_at AS request_expires_at,
               ae.audience_user_id::text AS audience_user_id,
               payment.amount_minor::text AS payment_amount_minor, payment.currency::text AS payment_currency,
               payment.method AS payment_method, payment.status AS payment_status,
               payment.from_user_id::text AS payment_from_user_id,
               payment.recorded_by_user_id::text AS payment_recorded_by_user_id,
               grp.name AS group_name,
               (grp.state = 'ACTIVE' AND EXISTS (
                 SELECT 1 FROM group_members member
                 WHERE member.group_id = grp.id AND member.user_id = ae.audience_user_id AND member.left_at IS NULL
               )) AS group_member,
               EXISTS (
                 SELECT 1 FROM friendships friendship
                 WHERE friendship.user_low_id = LEAST(ae.audience_user_id, ae.actor_user_id)
                   AND friendship.user_high_id = GREATEST(ae.audience_user_id, ae.actor_user_id)
               ) AS friendship_active,
               EXISTS (
                 SELECT 1 FROM blocked_users block
                 WHERE (block.blocker_id = ae.audience_user_id AND block.blocked_id = ae.actor_user_id)
                    OR (block.blocker_id = ae.actor_user_id AND block.blocked_id = ae.audience_user_id)
               ) AS actor_blocked
        FROM activity_events ae
        LEFT JOIN users actor_user ON actor_user.id = ae.actor_user_id
        LEFT JOIN profiles actor ON actor.user_id = ae.actor_user_id
        LEFT JOIN account_expenses expense ON expense.id = ae.aggregate_id AND ae.event_type = 'EXPENSE_CREATED'
        LEFT JOIN friend_requests request ON request.id = ae.aggregate_id AND ae.event_type = 'FRIEND_REQUEST_RECEIVED'
        LEFT JOIN payments payment ON payment.id = ae.aggregate_id AND ae.event_type LIKE 'PAYMENT\_%'
        LEFT JOIN groups grp ON grp.id = ae.aggregate_id AND ae.event_type = 'GROUP_MEMBER_ADDED'
        WHERE ae.audience_user_id = ${userId}::uuid
        ORDER BY ae.projected_at DESC, ae.id DESC
        LIMIT ${limit + 1}
      `;

  const page = rows.slice(0, limit);
  const details = await noteDetails(sql, userId, page);
  const [counts] = await sql`
    SELECT COUNT(*) FILTER (
      WHERE state.seen_projected_at IS NULL
         OR (event.projected_at, event.id) > (state.seen_projected_at, state.seen_event_id)
    )::integer AS unread_count
    FROM activity_events event
    LEFT JOIN activity_feed_state state ON state.user_id = event.audience_user_id
    WHERE event.audience_user_id = ${userId}::uuid
  `;
  const [latest] = await sql`
    SELECT projected_at, id::text FROM activity_events
    WHERE audience_user_id = ${userId}::uuid
    ORDER BY projected_at DESC, id DESC LIMIT 1
  `;
  return {
    events: page.map((row: any) => renderEvent(row, details)),
    nextCursor: rows.length > limit && page.length
      ? encodeActivityCursor(page[page.length - 1])
      : null,
    unreadCount: Number(counts?.unread_count ?? 0),
    markSeenCursor: latest ? encodeActivityCursor(latest) : null,
  };
}

interface NoteDetails {
  expenses: Map<string, Record<string, unknown>>;
  paymentGroups: Map<string, string>;
}

/**
 * Who paid, the viewer's part and the group, for the expense notes on a page, plus the group of
 * each payment note. One query each, so the feed queries stay as they are.
 */
async function noteDetails(sql: Sql, userId: string, page: any[]): Promise<NoteDetails> {
  const expenseIds = page
    .filter((row) => row.event_type === "EXPENSE_CREATED" && row.expense_title)
    .map((row) => String(row.aggregate_id));
  const paymentIds = page
    .filter((row) => PAYMENT_TYPES.has(String(row.event_type)) && row.payment_amount_minor)
    .map((row) => String(row.aggregate_id));
  const [expenseRows, paymentRows] = await Promise.all([
    expenseIds.length ? sql`
      SELECT e.id::text, grp.name AS group_name,
             payer.linked_user_id::text AS payer_id, payer.display_name_snapshot AS payer_name,
             COALESCE(json_agg(json_build_object('userId', share.linked_user_id, 'shareMinor', share.share_minor::text))
               FILTER (WHERE share.id IS NOT NULL), '[]') AS shares
      FROM account_expenses e
      LEFT JOIN groups grp ON grp.id = e.group_id
      LEFT JOIN LATERAL (
        SELECT linked_user_id, display_name_snapshot FROM expense_participants
        WHERE expense_id = e.id AND paid_minor > 0
        ORDER BY paid_minor DESC, creation_order LIMIT 1
      ) payer ON true
      LEFT JOIN expense_participants share ON share.expense_id = e.id AND share.share_minor > 0
      WHERE e.id = ANY(${expenseIds}::uuid[])
      GROUP BY e.id, grp.name, payer.linked_user_id, payer.display_name_snapshot
    ` : [],
    paymentIds.length ? sql`
      SELECT p.id::text, grp.name AS group_name
      FROM payments p JOIN groups grp ON grp.id = p.group_id
      WHERE p.id = ANY(${paymentIds}::uuid[])
    ` : [],
  ]);
  const expenses = new Map<string, Record<string, unknown>>();
  for (const row of expenseRows as any[]) {
    const shares = (Array.isArray(row.shares) ? row.shares : JSON.parse(String(row.shares)))
      .map((share: any) => ({ userId: share.userId ? String(share.userId) : null, shareMinor: BigInt(share.shareMinor) }));
    const payerId = row.payer_id ? String(row.payer_id) : null;
    const involvement = expenseInvolvement(userId, payerId, shares);
    expenses.set(String(row.id), {
      groupName: row.group_name ? String(row.group_name) : null,
      paidBy: {
        displayName: row.payer_name ? String(row.payer_name) : null,
        isYou: payerId === userId,
      },
      you: { kind: involvement.kind, amountMinor: Number(involvement.amountMinor) },
    });
  }
  const paymentGroups = new Map<string, string>();
  for (const row of paymentRows as any[]) paymentGroups.set(String(row.id), String(row.group_name));
  return { expenses, paymentGroups };
}

function renderEvent(row: any, details?: NoteDetails): Record<string, unknown> {
  const actorAvailable = row.actor_user_id && row.actor_status === "ACTIVE" && !row.actor_blocked;
  let target: Record<string, unknown> = { kind: "UNAVAILABLE" };
  if (row.event_type === "EXPENSE_CREATED" && row.expense_state === "ACTIVE") {
    target = { kind: "EXPENSE", id: String(row.aggregate_id) };
  } else if (row.event_type === "FRIEND_REQUEST_RECEIVED") {
    if (row.request_status === "PENDING" && new Date(row.request_expires_at).getTime() > Date.now() && !row.actor_blocked) {
      target = { kind: "FRIEND_REQUEST", id: String(row.aggregate_id) };
    } else if (row.friendship_active && actorAvailable) {
      target = { kind: "FRIEND_PROFILE", id: String(row.actor_user_id) };
    }
  } else if (row.event_type === "FRIENDSHIP_CREATED" && row.friendship_active && actorAvailable) {
    target = { kind: "FRIEND_PROFILE", id: String(row.actor_user_id) };
  }
  if (row.event_type === "GROUP_MEMBER_ADDED" && row.group_member) {
    target = { kind: "GROUP", id: String(row.aggregate_id) };
  }
  if (PAYMENT_TYPES.has(String(row.event_type)) && row.payment_amount_minor && actorAvailable) {
    target = { kind: "PAYMENT", id: String(row.aggregate_id) };
  }
  return {
    id: String(row.id),
    type: String(row.event_type),
    actor: actorAvailable ? {
      userId: String(row.actor_user_id),
      displayName: String(row.actor_display_name),
      avatarAvailable: Boolean(row.actor_avatar_object_key),
      character: row.actor_character_key ? String(row.actor_character_key) : null,
    } : null,
    target,
    occurredAt: new Date(row.occurred_at).toISOString(),
    ...(PAYMENT_TYPES.has(String(row.event_type)) && row.payment_amount_minor ? {
      payment: {
        amountMinor: Number(row.payment_amount_minor),
        currency: String(row.payment_currency),
        method: String(row.payment_method),
        status: String(row.payment_status),
        direction: row.payment_from_user_id === row.audience_user_id ? "YOU_PAID" : "THEY_PAID",
        recordedByYou: row.payment_recorded_by_user_id === row.audience_user_id,
        groupName: details?.paymentGroups.get(String(row.aggregate_id)) ?? null,
      },
    } : {}),
    ...(row.event_type === "GROUP_MEMBER_ADDED" && row.group_name ? {
      group: { id: String(row.aggregate_id), name: String(row.group_name) },
    } : {}),
    ...(row.event_type === "EXPENSE_CREATED" && row.expense_title ? {
      expense: {
        title: String(row.expense_title),
        amountMinor: Number(row.total_minor),
        currency: String(row.currency),
        date: dateOnly(row.transaction_date),
        ...(details?.expenses.get(String(row.aggregate_id)) ?? {}),
      },
    } : {}),
  };
}

function encodeActivityCursor(row: any): string {
  return encodeCursor({
    projectedAt: new Date(row.projected_at).toISOString(),
    id: String(row.id),
  });
}

function parseActivityCursor(value: string): { projectedAt: string; id: string } {
  const cursor = decodeCursor(value);
  if (!cursor || !cursor.projectedAt || !cursor.id ||
      Number.isNaN(Date.parse(cursor.projectedAt)) || !isUuid(cursor.id)) {
    throw new V2HttpError(400, "INVALID_CURSOR");
  }
  return { projectedAt: cursor.projectedAt, id: cursor.id };
}

export async function runActivityProjection(env: WorkerEnv): Promise<void> {
  if (env.ACCOUNT_FOUNDATION_ENABLED !== "true" || env.ACTIVITY_ENABLED !== "true") return;
  const sql = database(env);
  try {
    await projectActivityEvents(sql);
  } finally {
    await sql.end();
  }
}

export async function projectActivityEvents(sql: Sql): Promise<void> {
  await sql.begin(async (tx) => {
    const events = await tx`
      SELECT outbox.id::text, outbox.actor_user_id::text, outbox.aggregate_id::text,
             outbox.event_type, outbox.payload, outbox.created_at
      FROM outbox_events outbox
      WHERE outbox.activity_projected_at IS NULL
        AND outbox.event_type IN (
          'EXPENSE_CREATED', 'FRIEND_REQUEST_CREATED', 'FRIENDSHIP_CREATED',
          'PAYMENT_RECORDED', 'PAYMENT_CONFIRMED', 'PAYMENT_UNDONE', 'PAYMENT_NOT_RECEIVED',
          'GROUP_MEMBER_ADDED'
        )
      ORDER BY outbox.created_at, outbox.id
      LIMIT 100
      FOR UPDATE OF outbox SKIP LOCKED
    `;
    for (const event of events as any[]) {
      if (!ACTIVITY_TYPES.has(String(event.event_type))) continue;
      if (event.event_type === "EXPENSE_CREATED") {
        await tx`
          INSERT INTO activity_events (
            dedupe_key, source_outbox_id, audience_user_id, actor_user_id,
            event_type, aggregate_id, occurred_at
          )
          SELECT 'outbox:' || ${event.id} || ':' || audience.user_id::text,
                 ${event.id}::uuid, audience.user_id, ${event.actor_user_id}::uuid,
                 'EXPENSE_CREATED', ${event.aggregate_id}::uuid, ${event.created_at}
          FROM account_expenses expense
          CROSS JOIN LATERAL (
              SELECT expense.owner_user_id AS user_id
              UNION
              SELECT participant.linked_user_id FROM expense_participants participant
              WHERE participant.expense_id = expense.id AND participant.linked_user_id IS NOT NULL
          ) audience
          WHERE expense.id = ${event.aggregate_id}::uuid
          ON CONFLICT (dedupe_key) DO NOTHING
        `;
      } else if (PAYMENT_TYPES.has(String(event.event_type))) {
        // A payment note goes to the other person only; the actor already knows.
        const audience = stringValue(objectValue(event.payload).audienceUserId);
        if (isUuid(audience)) {
          await tx`
            INSERT INTO activity_events (
              dedupe_key, source_outbox_id, audience_user_id, actor_user_id,
              event_type, aggregate_id, occurred_at
            )
            SELECT 'outbox:' || ${event.id} || ':' || ${audience},
                   ${event.id}::uuid, ${audience}::uuid, ${event.actor_user_id}::uuid,
                   ${event.event_type}, payment.id, ${event.created_at}
            FROM payments payment
            WHERE payment.id = ${event.aggregate_id}::uuid
              AND ${audience}::uuid IN (payment.from_user_id, payment.to_user_id)
            ON CONFLICT (dedupe_key) DO NOTHING
          `;
        }
      } else if (event.event_type === "GROUP_MEMBER_ADDED") {
        // "Added you to a group" goes to the person who was added.
        const audience = stringValue(objectValue(event.payload).audienceUserId);
        if (isUuid(audience)) {
          await tx`
            INSERT INTO activity_events (
              dedupe_key, source_outbox_id, audience_user_id, actor_user_id,
              event_type, aggregate_id, occurred_at
            )
            SELECT 'outbox:' || ${event.id} || ':' || ${audience},
                   ${event.id}::uuid, ${audience}::uuid, ${event.actor_user_id}::uuid,
                   'GROUP_MEMBER_ADDED', grp.id, ${event.created_at}
            FROM groups grp
            WHERE grp.id = ${event.aggregate_id}::uuid
            ON CONFLICT (dedupe_key) DO NOTHING
          `;
        }
      } else if (event.event_type === "FRIEND_REQUEST_CREATED") {
        await tx`
          INSERT INTO activity_events (
            dedupe_key, source_outbox_id, audience_user_id, actor_user_id,
            event_type, aggregate_id, occurred_at
          )
          SELECT 'outbox:' || ${event.id} || ':' || request.recipient_id::text,
                 ${event.id}::uuid, request.recipient_id, request.requester_id,
                 'FRIEND_REQUEST_RECEIVED', request.id, request.created_at
          FROM friend_requests request WHERE request.id = ${event.aggregate_id}::uuid
          ON CONFLICT (dedupe_key) DO NOTHING
        `;
      } else {
        const payload = objectValue(event.payload);
        const low = stringValue(payload.userLowId);
        const high = stringValue(payload.userHighId);
        if (isUuid(low) && isUuid(high)) {
          await tx`
            INSERT INTO activity_events (
              dedupe_key, source_outbox_id, audience_user_id, actor_user_id,
              event_type, aggregate_id, occurred_at
            )
            SELECT 'outbox:' || ${event.id} || ':' || audience.user_id::text,
                   ${event.id}::uuid, audience.user_id,
                   CASE WHEN audience.user_id = ${low}::uuid THEN ${high}::uuid ELSE ${low}::uuid END,
                   'FRIENDSHIP_CREATED', ${event.aggregate_id}::uuid, ${event.created_at}
            FROM (VALUES (${low}::uuid), (${high}::uuid)) audience(user_id)
            ON CONFLICT (dedupe_key) DO NOTHING
          `;
        }
      }
      await tx`
        INSERT INTO activity_projection_receipts (outbox_event_id)
        VALUES (${event.id}::uuid)
        ON CONFLICT (outbox_event_id) DO NOTHING
      `;
      await tx`UPDATE outbox_events SET activity_projected_at = now() WHERE id = ${event.id}::uuid`;
    }
  });
}

function objectValue(value: unknown): Record<string, unknown> {
  if (value && typeof value === "object" && !Array.isArray(value)) return value as Record<string, unknown>;
  if (typeof value === "string") {
    try { return objectValue(JSON.parse(value)); } catch { return {}; }
  }
  return {};
}

function stringValue(value: unknown): string {
  return typeof value === "string" ? value : "";
}

function isUuid(value: string): boolean {
  return /^[0-9a-f]{8}-[0-9a-f]{4}-[1-5][0-9a-f]{3}-[89ab][0-9a-f]{3}-[0-9a-f]{12}$/iu.test(value);
}
