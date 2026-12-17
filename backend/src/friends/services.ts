import type { Sql } from "postgres";
import type { ActiveAccount, ServiceResult } from "../v2/platform";
import {
  base64Url,
  configuredLimit,
  decodeCursor,
  encodeCursor,
  enforceRateLimit,
  insertOutbox,
  pageSize,
  runIdempotent,
  sha256Bytes,
  sha256Hex,
  V2HttpError,
} from "../v2/platform";
import type { WorkerEnv } from "../v2/types";
import { publicProfile } from "./models";
import {
  enforceFriendCapacity,
  ensureNotBlocked,
  lockPair,
  relationshipDetails,
  relationshipState,
  requireActiveTarget,
} from "./policies";
import { decodeInviteToken } from "./validation";

export interface SocialContext {
  sql: Sql;
  account: ActiveAccount;
  env: WorkerEnv;
}

export async function listFriends(context: SocialContext, url: URL): Promise<ServiceResult> {
  const { sql, account } = context;
  const limit = pageSize(url);
  const cursor = friendPageCursor(url.searchParams.get("cursor"));
  const rows = await sql`
    WITH actor_friends AS (
      SELECT f.user_high_id AS friend_user_id, f.created_at
      FROM friendships f WHERE f.user_low_id = ${account.userId}::uuid
      UNION ALL
      SELECT f.user_low_id AS friend_user_id, f.created_at
      FROM friendships f WHERE f.user_high_id = ${account.userId}::uuid
    ), visible AS (
      SELECT af.friend_user_id, af.created_at, fu.last_used_at,
             p.username, p.display_name, p.avatar_object_key, p.character_key
      FROM actor_friends af
      JOIN users u ON u.id = af.friend_user_id AND u.status = 'ACTIVE'
      JOIN profiles p ON p.user_id = u.id
      LEFT JOIN friend_usage fu
        ON fu.owner_user_id = ${account.userId}::uuid
       AND fu.friend_user_id = af.friend_user_id
    )
    SELECT friend_user_id::text AS user_id, username, display_name, lower(display_name) AS sort_name,
           avatar_object_key, character_key, created_at, last_used_at
    FROM visible
    WHERE (${cursor?.used ?? null}::int IS NULL OR
      ((last_used_at IS NOT NULL)::int < ${cursor?.used ?? null}::int) OR
      ((last_used_at IS NOT NULL)::int = ${cursor?.used ?? null}::int AND (
        (${cursor?.used ?? null}::int = 1 AND (
          last_used_at < ${cursor?.time ?? null}::timestamptz OR
          (last_used_at = ${cursor?.time ?? null}::timestamptz AND (
            lower(display_name) > ${cursor?.name ?? null} OR
            (lower(display_name) = ${cursor?.name ?? null} AND friend_user_id > ${cursor?.id ?? null}::uuid)
          ))
        )) OR
        (${cursor?.used ?? null}::int = 0 AND (
          lower(display_name) > ${cursor?.name ?? null} OR
          (lower(display_name) = ${cursor?.name ?? null} AND friend_user_id > ${cursor?.id ?? null}::uuid)
        ))
      )))
    ORDER BY (last_used_at IS NOT NULL) DESC, last_used_at DESC NULLS LAST,
             lower(display_name) ASC, friend_user_id ASC
    LIMIT ${limit + 1}
  `;
  const page = rows.slice(0, limit);
  const next = rows.length > limit ? page.at(-1) : undefined;
  return {
    status: 200,
    body: {
      items: page.map((row) => ({
        ...publicProfile(row as any, "FRIEND"),
        friendshipCreatedAt: new Date(row.created_at).toISOString(),
        lastUsedAt: row.last_used_at ? new Date(row.last_used_at).toISOString() : null,
      })),
      nextCursor: next ? encodeCursor({
        used: next.last_used_at ? "1" : "0",
        time: next.last_used_at ? new Date(next.last_used_at).toISOString() : "",
        name: String(next.sort_name),
        id: String(next.user_id),
      }) : null,
    },
  };
}

export async function listFriendRequests(context: SocialContext, url: URL): Promise<ServiceResult> {
  const { sql, account } = context;
  const direction = url.searchParams.get("direction");
  if (direction !== "incoming" && direction !== "outgoing") {
    throw new V2HttpError(400, "INVALID_INPUT");
  }
  await expireRequestsForUser(sql, account.userId);
  const limit = pageSize(url);
  const cursor = pageCursor(url.searchParams.get("cursor"));
  const rows = direction === "incoming"
    ? await sql`
        SELECT r.id::text AS request_id, r.created_at, r.expires_at,
               p.user_id::text, p.username, p.display_name, p.avatar_object_key, p.character_key
        FROM friend_requests r
        JOIN users u ON u.id = r.requester_id AND u.status = 'ACTIVE'
        JOIN profiles p ON p.user_id = u.id
        WHERE r.recipient_id = ${account.userId}::uuid AND r.status = 'PENDING'
          AND (${cursor?.time ?? null}::timestamptz IS NULL OR
            (r.created_at, r.id) < (${cursor?.time ?? null}::timestamptz, ${cursor?.id ?? null}::uuid))
        ORDER BY r.created_at DESC, r.id DESC
        LIMIT ${limit + 1}
      `
    : await sql`
        SELECT r.id::text AS request_id, r.created_at, r.expires_at,
               p.user_id::text, p.username, p.display_name, p.avatar_object_key, p.character_key
        FROM friend_requests r
        JOIN users u ON u.id = r.recipient_id AND u.status = 'ACTIVE'
        JOIN profiles p ON p.user_id = u.id
        WHERE r.requester_id = ${account.userId}::uuid AND r.status = 'PENDING'
          AND (${cursor?.time ?? null}::timestamptz IS NULL OR
            (r.created_at, r.id) < (${cursor?.time ?? null}::timestamptz, ${cursor?.id ?? null}::uuid))
        ORDER BY r.created_at DESC, r.id DESC
        LIMIT ${limit + 1}
      `;
  const [count] = await sql`
    SELECT count(*)::int AS count
    FROM friend_requests
    WHERE recipient_id = ${account.userId}::uuid
      AND status = 'PENDING' AND expires_at > now()
  `;
  const page = rows.slice(0, limit);
  const next = rows.length > limit ? page.at(-1) : undefined;
  return {
    status: 200,
    body: {
      items: page.map((row) => ({
        requestId: String(row.request_id),
        direction: direction.toUpperCase(),
        profile: publicProfile(row as any, direction === "incoming" ? "INCOMING_REQUEST" : "OUTGOING_REQUEST"),
        createdAt: new Date(row.created_at).toISOString(),
        expiresAt: new Date(row.expires_at).toISOString(),
      })),
      nextCursor: next ? encodeCursor({
        time: new Date(next.created_at).toISOString(),
        id: String(next.request_id),
      }) : null,
      pendingIncomingCount: Number(count.count),
    },
  };
}

export async function searchExactUsername(context: SocialContext, username: string): Promise<ServiceResult> {
  const { sql, account, env } = context;
  await enforceRateLimit(
    sql,
    account.userId,
    "friends-search",
    configuredLimit(env.FRIEND_SEARCHES_PER_MINUTE, 30, 300),
    "minute",
  );
  const [row] = await sql`
    SELECT u.id::text AS user_id, p.username, p.display_name, p.avatar_object_key, p.character_key
    FROM profiles p
    JOIN users u ON u.id = p.user_id AND u.status = 'ACTIVE'
    WHERE p.username_normalized = ${username}
      AND NOT EXISTS (
        SELECT 1 FROM blocked_users b
        WHERE (b.blocker_id = ${account.userId}::uuid AND b.blocked_id = u.id)
           OR (b.blocker_id = u.id AND b.blocked_id = ${account.userId}::uuid)
      )
    LIMIT 1
  `;
  if (!row) return { status: 200, body: { result: null } };
  const relationship = await relationshipDetails(sql, account.userId, String(row.user_id));
  return {
    status: 200,
    body: {
      result: publicProfile(row as any, relationship.state, relationship.pendingRequestId),
    },
  };
}

export async function sendFriendRequest(
  context: SocialContext,
  request: Request,
  recipientUserId: string,
): Promise<ServiceResult> {
  const { sql, account, env } = context;
  if (recipientUserId === account.userId) throw new V2HttpError(400, "INVALID_INPUT");
  return sql.begin((tx) => runIdempotent(
    tx,
    request,
    account.userId,
    "FRIEND_REQUEST_SEND",
    { recipientUserId },
    async () => {
      await enforceRateLimit(
        tx as any,
        account.userId,
        "friend-request-create",
        configuredLimit(env.FRIEND_REQUESTS_PER_DAY, 20, 200),
        "day",
      );
      await requireActiveTarget(tx, recipientUserId);
      await lockPair(tx, account.userId, recipientUserId);
      await ensureNotBlocked(tx, account.userId, recipientUserId);
      await expirePairRequests(tx, account.userId, recipientUserId);

      const [friendship] = await tx`
        SELECT created_at FROM friendships
        WHERE user_low_id = LEAST(${account.userId}::uuid, ${recipientUserId}::uuid)
          AND user_high_id = GREATEST(${account.userId}::uuid, ${recipientUserId}::uuid)
      `;
      if (friendship) {
        return { status: 200, body: { relationshipState: "FRIEND" } };
      }

      const [pending] = await tx`
        SELECT id::text, requester_id::text, recipient_id::text, created_at, expires_at
        FROM friend_requests
        WHERE pair_low_id = LEAST(${account.userId}::uuid, ${recipientUserId}::uuid)
          AND pair_high_id = GREATEST(${account.userId}::uuid, ${recipientUserId}::uuid)
          AND status = 'PENDING'
        FOR UPDATE
      `;
      if (pending && String(pending.requester_id) === account.userId) {
        return { status: 200, body: requestMutationPayload(pending, "OUTGOING_REQUEST") };
      }
      if (pending) {
        await enforceFriendCapacity(
          tx,
          account.userId,
          recipientUserId,
          configuredLimit(env.FRIEND_SAFETY_LIMIT, 2_000, 10_000),
        );
        await tx`
          UPDATE friend_requests SET status = 'ACCEPTED', resolved_at = now()
          WHERE id = ${String(pending.id)}::uuid AND status = 'PENDING'
        `;
        const [created] = await tx`
          INSERT INTO friendships (user_low_id, user_high_id, created_by_request_id)
          VALUES (
            LEAST(${account.userId}::uuid, ${recipientUserId}::uuid),
            GREATEST(${account.userId}::uuid, ${recipientUserId}::uuid),
            ${String(pending.id)}::uuid
          )
          ON CONFLICT (user_low_id, user_high_id) DO UPDATE SET created_at = friendships.created_at
          RETURNING user_low_id::text AS aggregate_id, created_at
        `;
        await insertOutbox(tx, {
          actorUserId: account.userId,
          aggregateType: "FRIENDSHIP",
          aggregateId: String(created.aggregate_id),
          eventType: "FRIENDSHIP_CREATED",
          payload: friendshipAudience(account.userId, recipientUserId),
        });
        return { status: 200, body: { relationshipState: "FRIEND", createdAt: new Date(created.created_at).toISOString() } };
      }

      const [cooldown] = await tx`
        SELECT declined_cooldown_until
        FROM friend_requests
        WHERE requester_id = ${account.userId}::uuid
          AND recipient_id = ${recipientUserId}::uuid
          AND status = 'DECLINED' AND declined_cooldown_until > now()
        ORDER BY declined_cooldown_until DESC LIMIT 1
      `;
      if (cooldown) {
        throw new V2HttpError(409, "REQUEST_COOLDOWN_ACTIVE", {
          retryAfter: new Date(cooldown.declined_cooldown_until).toISOString(),
        });
      }
      const [created] = await tx`
        INSERT INTO friend_requests (requester_id, recipient_id)
        VALUES (${account.userId}::uuid, ${recipientUserId}::uuid)
        RETURNING id::text, requester_id::text, recipient_id::text, created_at, expires_at
      `;
      await insertOutbox(tx, {
        actorUserId: account.userId,
        aggregateType: "FRIEND_REQUEST",
        aggregateId: String(created.id),
        eventType: "FRIEND_REQUEST_CREATED",
      });
      return { status: 201, body: requestMutationPayload(created, "OUTGOING_REQUEST") };
    },
  ));
}

export async function resolveFriendRequest(
  context: SocialContext,
  request: Request,
  requestId: string,
  action: "ACCEPT" | "DECLINE" | "CANCEL",
): Promise<ServiceResult> {
  const { sql, account, env } = context;
  return sql.begin((tx) => runIdempotent(
    tx,
    request,
    account.userId,
    `FRIEND_REQUEST_${action}`,
    { requestId },
    async () => {
      const [initial] = action === "CANCEL"
        ? await tx`
            SELECT id::text, requester_id::text, recipient_id::text
            FROM friend_requests
            WHERE id = ${requestId}::uuid AND requester_id = ${account.userId}::uuid
              AND status = 'PENDING'
          `
        : await tx`
            SELECT id::text, requester_id::text, recipient_id::text
            FROM friend_requests
            WHERE id = ${requestId}::uuid AND recipient_id = ${account.userId}::uuid
              AND status = 'PENDING'
          `;
      if (!initial) throw new V2HttpError(404, "RELATIONSHIP_NOT_FOUND");
      const otherUserId = action === "CANCEL" ? String(initial.recipient_id) : String(initial.requester_id);
      await lockPair(tx, account.userId, otherUserId);
      const [current] = await tx`
        SELECT id::text, requester_id::text, recipient_id::text, expires_at
        FROM friend_requests
        WHERE id = ${requestId}::uuid AND status = 'PENDING'
        FOR UPDATE
      `;
      if (!current) throw new V2HttpError(404, "RELATIONSHIP_NOT_FOUND");
      if (new Date(current.expires_at).getTime() <= Date.now()) {
        await tx`UPDATE friend_requests SET status = 'EXPIRED', resolved_at = now() WHERE id = ${requestId}::uuid`;
        throw new V2HttpError(410, "RELATIONSHIP_NOT_FOUND");
      }

      if (action === "ACCEPT") {
        await requireActiveTarget(tx, otherUserId);
        await ensureNotBlocked(tx, account.userId, otherUserId);
        await enforceFriendCapacity(
          tx,
          account.userId,
          otherUserId,
          configuredLimit(env.FRIEND_SAFETY_LIMIT, 2_000, 10_000),
        );
        await tx`UPDATE friend_requests SET status = 'ACCEPTED', resolved_at = now() WHERE id = ${requestId}::uuid`;
        const [friendship] = await tx`
          INSERT INTO friendships (user_low_id, user_high_id, created_by_request_id)
          VALUES (
            LEAST(${account.userId}::uuid, ${otherUserId}::uuid),
            GREATEST(${account.userId}::uuid, ${otherUserId}::uuid),
            ${requestId}::uuid
          )
          ON CONFLICT (user_low_id, user_high_id) DO UPDATE SET created_at = friendships.created_at
          RETURNING user_low_id::text AS aggregate_id, created_at
        `;
        await insertOutbox(tx, {
          actorUserId: account.userId,
          aggregateType: "FRIENDSHIP",
          aggregateId: String(friendship.aggregate_id),
          eventType: "FRIENDSHIP_CREATED",
          payload: friendshipAudience(account.userId, otherUserId),
        });
        return { status: 200, body: { relationshipState: "FRIEND", createdAt: new Date(friendship.created_at).toISOString() } };
      }

      const status = action === "DECLINE" ? "DECLINED" : "CANCELLED";
      const [updated] = await tx`
        UPDATE friend_requests SET status = ${status}, resolved_at = now()
        WHERE id = ${requestId}::uuid
        RETURNING id::text, declined_cooldown_until, resolved_at
      `;
      await insertOutbox(tx, {
        actorUserId: account.userId,
        aggregateType: "FRIEND_REQUEST",
        aggregateId: requestId,
        eventType: action === "DECLINE" ? "FRIEND_REQUEST_DECLINED" : "FRIEND_REQUEST_CANCELLED",
      });
      return {
        status: 200,
        body: {
          requestId,
          relationshipState: "NONE",
          resolvedAt: new Date(updated.resolved_at).toISOString(),
          ...(updated.declined_cooldown_until
            ? { retryAfter: new Date(updated.declined_cooldown_until).toISOString() }
            : {}),
        },
      };
    },
  ));
}

function friendshipAudience(firstUserId: string, secondUserId: string): Record<string, unknown> {
  const [userLowId, userHighId] = [firstUserId, secondUserId].sort();
  return { userLowId, userHighId };
}

export async function removeFriend(
  context: SocialContext,
  request: Request,
  targetUserId: string,
): Promise<ServiceResult> {
  const { sql, account } = context;
  return sql.begin((tx) => runIdempotent(
    tx,
    request,
    account.userId,
    "FRIEND_REMOVE",
    { targetUserId },
    async () => {
      await lockPair(tx, account.userId, targetUserId);
      const [removed] = await tx`
        DELETE FROM friendships
        WHERE user_low_id = LEAST(${account.userId}::uuid, ${targetUserId}::uuid)
          AND user_high_id = GREATEST(${account.userId}::uuid, ${targetUserId}::uuid)
        RETURNING user_low_id::text AS aggregate_id
      `;
      if (!removed) throw new V2HttpError(404, "RELATIONSHIP_NOT_FOUND");
      await tx`
        DELETE FROM friend_usage
        WHERE (owner_user_id = ${account.userId}::uuid AND friend_user_id = ${targetUserId}::uuid)
           OR (owner_user_id = ${targetUserId}::uuid AND friend_user_id = ${account.userId}::uuid)
      `;
      await insertOutbox(tx, {
        actorUserId: account.userId,
        aggregateType: "FRIENDSHIP",
        aggregateId: String(removed.aggregate_id),
        eventType: "FRIENDSHIP_REMOVED",
      });
      return { status: 200, body: { relationshipState: "NONE" } };
    },
  ));
}

export async function blockUser(
  context: SocialContext,
  request: Request,
  targetUserId: string,
): Promise<ServiceResult> {
  const { sql, account } = context;
  if (targetUserId === account.userId) throw new V2HttpError(400, "INVALID_INPUT");
  return sql.begin((tx) => runIdempotent(
    tx,
    request,
    account.userId,
    "USER_BLOCK",
    { targetUserId },
    async () => {
      await requireActiveTarget(tx, targetUserId);
      await lockPair(tx, account.userId, targetUserId);
      const [blocked] = await tx`
        INSERT INTO blocked_users (blocker_id, blocked_id)
        VALUES (${account.userId}::uuid, ${targetUserId}::uuid)
        ON CONFLICT (blocker_id, blocked_id) DO UPDATE SET created_at = blocked_users.created_at
        RETURNING blocker_id::text AS aggregate_id, created_at
      `;
      await tx`
        DELETE FROM friend_usage
        WHERE (owner_user_id = ${account.userId}::uuid AND friend_user_id = ${targetUserId}::uuid)
           OR (owner_user_id = ${targetUserId}::uuid AND friend_user_id = ${account.userId}::uuid)
      `;
      await insertOutbox(tx, {
        actorUserId: account.userId,
        aggregateType: "BLOCK",
        aggregateId: String(blocked.aggregate_id),
        eventType: "USER_BLOCKED",
      });
      return { status: 200, body: { relationshipState: "BLOCKED", createdAt: new Date(blocked.created_at).toISOString() } };
    },
  ));
}

export async function unblockUser(
  context: SocialContext,
  request: Request,
  targetUserId: string,
): Promise<ServiceResult> {
  const { sql, account } = context;
  return sql.begin((tx) => runIdempotent(
    tx,
    request,
    account.userId,
    "USER_UNBLOCK",
    { targetUserId },
    async () => {
      await lockPair(tx, account.userId, targetUserId);
      const [removed] = await tx`
        DELETE FROM blocked_users
        WHERE blocker_id = ${account.userId}::uuid AND blocked_id = ${targetUserId}::uuid
        RETURNING blocker_id::text AS aggregate_id
      `;
      if (!removed) throw new V2HttpError(404, "RELATIONSHIP_NOT_FOUND");
      await insertOutbox(tx, {
        actorUserId: account.userId,
        aggregateType: "BLOCK",
        aggregateId: String(removed.aggregate_id),
        eventType: "USER_UNBLOCKED",
      });
      return { status: 200, body: { relationshipState: "NONE" } };
    },
  ));
}

export async function listBlockedUsers(context: SocialContext, url: URL): Promise<ServiceResult> {
  const { sql, account } = context;
  const limit = pageSize(url);
  const cursor = pageCursor(url.searchParams.get("cursor"));
  const rows = await sql`
    SELECT b.blocked_id::text AS user_id, b.created_at,
           p.username, p.display_name, p.avatar_object_key, p.character_key
    FROM blocked_users b
    JOIN users u ON u.id = b.blocked_id AND u.status = 'ACTIVE'
    JOIN profiles p ON p.user_id = u.id
    WHERE b.blocker_id = ${account.userId}::uuid
      AND (${cursor?.time ?? null}::timestamptz IS NULL OR
        (b.created_at, b.blocked_id) < (${cursor?.time ?? null}::timestamptz, ${cursor?.id ?? null}::uuid))
    ORDER BY b.created_at DESC, b.blocked_id DESC
    LIMIT ${limit + 1}
  `;
  const page = rows.slice(0, limit);
  const next = rows.length > limit ? page.at(-1) : undefined;
  return {
    status: 200,
    body: {
      items: page.map((row) => ({
        profile: publicProfile(row as any, "NONE"),
        blockedAt: new Date(row.created_at).toISOString(),
      })),
      nextCursor: next ? encodeCursor({
        time: new Date(next.created_at).toISOString(),
        id: String(next.user_id),
      }) : null,
    },
  };
}

export async function createInvite(context: SocialContext, request: Request): Promise<ServiceResult> {
  const { sql, account, env } = context;
  return sql.begin((tx) => runIdempotent(
    tx,
    request,
    account.userId,
    "FRIEND_INVITE_CREATE",
    {},
    async () => {
      await enforceRateLimit(
        tx as any,
        account.userId,
        "friend-invite-create",
        configuredLimit(env.FRIEND_INVITES_PER_DAY, 10, 100),
        "day",
      );
      const rawBytes = crypto.getRandomValues(new Uint8Array(32));
      const token = base64Url(rawBytes);
      const tokenHash = await sha256Bytes(rawBytes);
      const [invite] = await tx`
        INSERT INTO friend_invites (inviter_id, token_hash)
        VALUES (${account.userId}::uuid, ${tokenHash})
        RETURNING id::text, expires_at
      `;
      await insertOutbox(tx, {
        actorUserId: account.userId,
        aggregateType: "FRIEND_INVITE",
        aggregateId: String(invite.id),
        eventType: "FRIEND_INVITE_CREATED",
      });
      const expiresAt = new Date(invite.expires_at).toISOString();
      const invitationUrl = new URL(`/i/${token}`, env.PUBLIC_WEB_BASE_URL ?? "https://setry.app").toString();
      return {
        status: 201,
        body: { inviteId: String(invite.id), token, invitationUrl, expiresAt },
        // Never persist the raw token or URL containing it in idempotency storage.
        storedBody: { inviteId: String(invite.id), token: null, invitationUrl: null, expiresAt, tokenAlreadyReturned: true },
      };
    },
  ));
}

export async function resolveInvite(
  context: SocialContext,
  rawToken: string,
): Promise<ServiceResult> {
  const { sql, account } = context;
  const tokenHash = await sha256Bytes(decodeInviteToken(rawToken));
  const [invite] = await sql`
    SELECT i.id::text, i.inviter_id::text, i.state, i.expires_at,
           p.user_id::text, p.username, p.display_name, p.avatar_object_key, p.character_key
    FROM friend_invites i
    JOIN users u ON u.id = i.inviter_id AND u.status = 'ACTIVE'
    JOIN profiles p ON p.user_id = u.id
    WHERE i.token_hash = ${tokenHash}
    LIMIT 1
  `;
  if (!invite || invite.state !== "ACTIVE" || new Date(invite.expires_at).getTime() <= Date.now() ||
      String(invite.inviter_id) === account.userId) {
    throw new V2HttpError(404, "INVITE_UNAVAILABLE");
  }
  await ensureNotBlocked(sql, account.userId, String(invite.inviter_id));
  const state = await relationshipState(sql, account.userId, String(invite.inviter_id));
  return {
    status: 200,
    body: {
      inviteId: String(invite.id),
      inviter: publicProfile(invite as any, state),
      expiresAt: new Date(invite.expires_at).toISOString(),
      alreadyConnected: state === "FRIEND",
    },
  };
}

export async function consumeInvite(
  context: SocialContext,
  request: Request,
  rawToken: string,
  action: "ACCEPT" | "DECLINE",
): Promise<ServiceResult> {
  const { sql, account, env } = context;
  const tokenHash = await sha256Bytes(decodeInviteToken(rawToken));
  const safeTokenHash = await sha256Hex(tokenHash);
  const [expired] = await sql`
    UPDATE friend_invites
    SET state = 'EXPIRED'
    WHERE token_hash = ${tokenHash} AND state = 'ACTIVE' AND expires_at <= now()
    RETURNING id
  `;
  if (expired) throw new V2HttpError(410, "INVITE_UNAVAILABLE");
  return sql.begin((tx) => runIdempotent(
    tx,
    request,
    account.userId,
    `FRIEND_INVITE_${action}`,
    { tokenHash: safeTokenHash },
    async () => {
      const [initial] = await tx`
        SELECT id::text, inviter_id::text, state, expires_at
        FROM friend_invites WHERE token_hash = ${tokenHash}
      `;
      if (!initial || initial.state !== "ACTIVE" || String(initial.inviter_id) === account.userId) {
        throw new V2HttpError(404, "INVITE_UNAVAILABLE");
      }
      const inviterId = String(initial.inviter_id);
      await lockPair(tx, account.userId, inviterId);
      const [invite] = await tx`
        SELECT id::text, inviter_id::text, state, expires_at
        FROM friend_invites WHERE id = ${String(initial.id)}::uuid
        FOR UPDATE
      `;
      if (!invite || invite.state !== "ACTIVE") throw new V2HttpError(404, "INVITE_UNAVAILABLE");
      if (new Date(invite.expires_at).getTime() <= Date.now()) {
        await tx`UPDATE friend_invites SET state = 'EXPIRED' WHERE id = ${String(invite.id)}::uuid`;
        throw new V2HttpError(410, "INVITE_UNAVAILABLE");
      }
      await requireActiveTarget(tx, inviterId);
      await ensureNotBlocked(tx, account.userId, inviterId);

      if (action === "DECLINE") {
        await tx`
          UPDATE friend_invites
          SET state = 'DECLINED', consumed_at = now(), declined_by_user_id = ${account.userId}::uuid
          WHERE id = ${String(invite.id)}::uuid AND state = 'ACTIVE'
        `;
        await insertOutbox(tx, {
          actorUserId: account.userId,
          aggregateType: "FRIEND_INVITE",
          aggregateId: String(invite.id),
          eventType: "FRIEND_INVITE_DECLINED",
        });
        return { status: 200, body: { relationshipState: "NONE", inviteState: "DECLINED" } };
      }

      const currentState = await relationshipState(tx, account.userId, inviterId);
      if (currentState !== "FRIEND") {
        await enforceFriendCapacity(
          tx,
          account.userId,
          inviterId,
          configuredLimit(env.FRIEND_SAFETY_LIMIT, 2_000, 10_000),
        );
        await tx`
          INSERT INTO friendships (user_low_id, user_high_id)
          VALUES (
            LEAST(${account.userId}::uuid, ${inviterId}::uuid),
            GREATEST(${account.userId}::uuid, ${inviterId}::uuid)
          ) ON CONFLICT DO NOTHING
        `;
        await tx`
          UPDATE friend_requests SET status = 'ACCEPTED', resolved_at = now()
          WHERE pair_low_id = LEAST(${account.userId}::uuid, ${inviterId}::uuid)
            AND pair_high_id = GREATEST(${account.userId}::uuid, ${inviterId}::uuid)
            AND status = 'PENDING'
        `;
      }
      await tx`
        UPDATE friend_invites
        SET state = 'ACCEPTED', consumed_at = now(), accepted_by_user_id = ${account.userId}::uuid
        WHERE id = ${String(invite.id)}::uuid AND state = 'ACTIVE'
      `;
      await insertOutbox(tx, {
        actorUserId: account.userId,
        aggregateType: "FRIEND_INVITE",
        aggregateId: String(invite.id),
        eventType: "FRIEND_INVITE_ACCEPTED",
      });
      return { status: 200, body: { relationshipState: "FRIEND", inviteState: "ACCEPTED" } };
    },
  ));
}

export async function avatarObjectKey(
  context: SocialContext,
  targetUserId: string,
): Promise<string> {
  const { sql, account } = context;
  const [row] = await sql`
    SELECT p.avatar_object_key
    FROM users u JOIN profiles p ON p.user_id = u.id
    WHERE u.id = ${targetUserId}::uuid AND u.status = 'ACTIVE'
      AND p.avatar_object_key IS NOT NULL
      AND NOT EXISTS (
        SELECT 1 FROM blocked_users b
        WHERE (b.blocker_id = ${account.userId}::uuid AND b.blocked_id = u.id)
           OR (b.blocker_id = u.id AND b.blocked_id = ${account.userId}::uuid)
      )
    LIMIT 1
  `;
  if (!row) throw new V2HttpError(404, "AVATAR_NOT_FOUND");
  return String(row.avatar_object_key);
}

export async function runSocialMaintenance(sql: Sql): Promise<void> {
  await sql`
    UPDATE friend_requests SET status = 'EXPIRED', resolved_at = now()
    WHERE status = 'PENDING' AND expires_at <= now()
  `;
  await sql`
    UPDATE friend_invites SET state = 'EXPIRED'
    WHERE state = 'ACTIVE' AND expires_at <= now()
  `;
  await sql`DELETE FROM idempotency_records WHERE expires_at <= now()`;
}

async function expireRequestsForUser(sql: Sql, userId: string): Promise<void> {
  await sql`
    UPDATE friend_requests SET status = 'EXPIRED', resolved_at = now()
    WHERE status = 'PENDING' AND expires_at <= now()
      AND (requester_id = ${userId}::uuid OR recipient_id = ${userId}::uuid)
  `;
}

async function expirePairRequests(tx: any, firstUserId: string, secondUserId: string): Promise<void> {
  await tx`
    UPDATE friend_requests SET status = 'EXPIRED', resolved_at = now()
    WHERE pair_low_id = LEAST(${firstUserId}::uuid, ${secondUserId}::uuid)
      AND pair_high_id = GREATEST(${firstUserId}::uuid, ${secondUserId}::uuid)
      AND status = 'PENDING' AND expires_at <= now()
  `;
}

function requestMutationPayload(row: any, state: string): Record<string, unknown> {
  return {
    requestId: String(row.id),
    relationshipState: state,
    createdAt: new Date(row.created_at).toISOString(),
    expiresAt: new Date(row.expires_at).toISOString(),
  };
}

function pageCursor(value: string | null): { time: string; id: string } | null {
  const decoded = decodeCursor(value);
  if (!decoded) return null;
  const time = decoded.time;
  const id = decoded.id;
  if (!time || !id || !Number.isFinite(new Date(time).getTime()) ||
      !/^[0-9a-f]{8}-[0-9a-f]{4}-[1-5][0-9a-f]{3}-[89ab][0-9a-f]{3}-[0-9a-f]{12}$/iu.test(id)) {
    throw new V2HttpError(400, "INVALID_CURSOR");
  }
  return { time: new Date(time).toISOString(), id };
}

function friendPageCursor(value: string | null): { used: number; time: string | null; name: string; id: string } | null {
  const decoded = decodeCursor(value);
  if (!decoded) return null;
  const used = decoded.used === "1" ? 1 : decoded.used === "0" ? 0 : -1;
  const time = decoded.time || null;
  if (used < 0 || !decoded.name || !decoded.id ||
      (used === 1 && (!time || !Number.isFinite(new Date(time).getTime()))) ||
      !/^[0-9a-f]{8}-[0-9a-f]{4}-[1-5][0-9a-f]{3}-[89ab][0-9a-f]{3}-[0-9a-f]{12}$/iu.test(decoded.id)) {
    throw new V2HttpError(400, "INVALID_CURSOR");
  }
  return { used, time: time ? new Date(time).toISOString() : null, name: decoded.name, id: decoded.id };
}
