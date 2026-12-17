import type { Sql } from "postgres";
import type { RelationshipState } from "./models";
import { V2HttpError } from "../v2/platform";

export async function lockPair(tx: any, firstUserId: string, secondUserId: string): Promise<void> {
  if (firstUserId === secondUserId) throw new V2HttpError(400, "INVALID_INPUT");
  await tx`SELECT setry_lock_social_pair(${firstUserId}::uuid, ${secondUserId}::uuid)`;
}

export async function lockFriendCapacity(tx: any, firstUserId: string, secondUserId: string): Promise<void> {
  const ordered = [firstUserId, secondUserId].sort();
  for (const userId of ordered) {
    await tx`
      SELECT pg_advisory_xact_lock(
        hashtextextended('setry-friend-capacity:' || ${userId}::text, 1)
      )
    `;
  }
}

export async function requireActiveTarget(sql: Sql | any, userId: string): Promise<Record<string, any>> {
  const [row] = await sql`
    SELECT u.id::text AS user_id, p.username, p.display_name, p.avatar_object_key, p.character_key
    FROM users u
    JOIN profiles p ON p.user_id = u.id
    WHERE u.id = ${userId}::uuid AND u.status = 'ACTIVE'
    LIMIT 1
  `;
  if (!row) throw new V2HttpError(404, "RELATIONSHIP_NOT_FOUND");
  return row;
}

export async function ensureNotBlocked(sql: Sql | any, firstUserId: string, secondUserId: string): Promise<void> {
  const blocked = await sql`
    SELECT 1 FROM blocked_users
    WHERE (blocker_id = ${firstUserId}::uuid AND blocked_id = ${secondUserId}::uuid)
       OR (blocker_id = ${secondUserId}::uuid AND blocked_id = ${firstUserId}::uuid)
    LIMIT 1
  `;
  if (blocked.length) throw new V2HttpError(404, "RELATIONSHIP_NOT_FOUND");
}

export async function relationshipState(
  sql: Sql | any,
  actorUserId: string,
  targetUserId: string,
): Promise<RelationshipState> {
  return (await relationshipDetails(sql, actorUserId, targetUserId)).state;
}

export interface RelationshipDetails {
  state: RelationshipState;
  pendingRequestId: string | null;
}

/** Returns a pending id only to an actor who is the requester or recipient. */
export async function relationshipDetails(
  sql: Sql | any,
  actorUserId: string,
  targetUserId: string,
): Promise<RelationshipDetails> {
  if (actorUserId === targetUserId) return { state: "SELF", pendingRequestId: null };
  const [row] = await sql`
    SELECT
      EXISTS (
        SELECT 1 FROM friendships
        WHERE user_low_id = LEAST(${actorUserId}::uuid, ${targetUserId}::uuid)
          AND user_high_id = GREATEST(${actorUserId}::uuid, ${targetUserId}::uuid)
      ) AS friends,
      (
        SELECT id::text FROM friend_requests
        WHERE requester_id = ${targetUserId}::uuid AND recipient_id = ${actorUserId}::uuid
          AND status = 'PENDING' AND expires_at > now()
        ORDER BY created_at DESC LIMIT 1
      ) AS incoming_request_id,
      (
        SELECT id::text FROM friend_requests
        WHERE requester_id = ${actorUserId}::uuid AND recipient_id = ${targetUserId}::uuid
          AND status = 'PENDING' AND expires_at > now()
        ORDER BY created_at DESC LIMIT 1
      ) AS outgoing_request_id
  `;
  if (row.friends) return { state: "FRIEND", pendingRequestId: null };
  if (row.incoming_request_id) {
    return { state: "INCOMING_REQUEST", pendingRequestId: String(row.incoming_request_id) };
  }
  if (row.outgoing_request_id) {
    return { state: "OUTGOING_REQUEST", pendingRequestId: String(row.outgoing_request_id) };
  }
  return { state: "NONE", pendingRequestId: null };
}

export async function enforceFriendCapacity(
  tx: any,
  firstUserId: string,
  secondUserId: string,
  maximum: number,
): Promise<void> {
  await lockFriendCapacity(tx, firstUserId, secondUserId);
  const rows = await tx`
    SELECT user_id, count(*)::int AS friend_count
    FROM (
      SELECT user_low_id AS user_id FROM friendships
      WHERE user_low_id IN (${firstUserId}::uuid, ${secondUserId}::uuid)
         OR user_high_id IN (${firstUserId}::uuid, ${secondUserId}::uuid)
      UNION ALL
      SELECT user_high_id AS user_id FROM friendships
      WHERE user_low_id IN (${firstUserId}::uuid, ${secondUserId}::uuid)
         OR user_high_id IN (${firstUserId}::uuid, ${secondUserId}::uuid)
    ) friends
    WHERE user_id IN (${firstUserId}::uuid, ${secondUserId}::uuid)
    GROUP BY user_id
  `;
  if (rows.some((row: any) => Number(row.friend_count) >= maximum)) {
    throw new V2HttpError(409, "FRIEND_LIMIT_REACHED");
  }
}
