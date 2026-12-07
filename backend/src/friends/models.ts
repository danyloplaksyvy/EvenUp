export type RelationshipState = "SELF" | "FRIEND" | "INCOMING_REQUEST" | "OUTGOING_REQUEST" | "NONE";

export interface PublicProfileRow {
  user_id: unknown;
  username: unknown;
  display_name: unknown;
  avatar_object_key?: unknown;
}

export function publicProfile(
  row: PublicProfileRow,
  relationshipState: RelationshipState,
  pendingRequestId?: string | null,
): Record<string, unknown> {
  const userId = String(row.user_id);
  return {
    userId,
    username: String(row.username),
    displayName: String(row.display_name),
    relationshipState,
    ...(pendingRequestId !== undefined ? { pendingRequestId } : {}),
    avatar: {
      available: Boolean(row.avatar_object_key),
      url: row.avatar_object_key ? `/v2/users/${encodeURIComponent(userId)}/avatar` : null,
    },
  };
}
