import postgres, { type Sql } from "postgres";
import type { VerifiedIdentity, WorkerEnv } from "./types";

export interface ActiveAccount {
  userId: string;
  username: string;
  displayName: string;
  avatarAvailable: boolean;
}

export interface ServiceResult {
  status: number;
  body: Record<string, unknown>;
  storedBody?: Record<string, unknown>;
}

export class V2HttpError extends Error {
  constructor(
    readonly status: number,
    readonly code: string,
    readonly details?: Record<string, unknown>,
  ) {
    super(code);
  }
}

export function database(env: WorkerEnv, maximumConnections = 2): Sql {
  if (!env.HYPERDRIVE?.connectionString) {
    throw new V2HttpError(503, "DATABASE_UNAVAILABLE");
  }
  return postgres(env.HYPERDRIVE.connectionString, {
    prepare: false,
    max: maximumConnections,
    // Fail fast when the database is unreachable instead of holding the request for 30 s.
    connect_timeout: 5,
    idle_timeout: 20,
  });
}

export async function requireActiveAccount(
  sql: Sql,
  identity: VerifiedIdentity,
): Promise<ActiveAccount> {
  const [row] = await sql`
    SELECT u.id::text AS user_id, u.status, u.token_valid_after,
           p.username, p.display_name, p.avatar_object_key
    FROM users u
    LEFT JOIN profiles p ON p.user_id = u.id
    WHERE u.firebase_uid = ${identity.principal}
    LIMIT 1
  `;
  if (!row || !row.username) throw new V2HttpError(409, "ACCOUNT_ACTIVATION_REQUIRED");
  if (row.token_valid_after && identity.issuedAt * 1000 < new Date(row.token_valid_after).getTime()) {
    throw new V2HttpError(401, "TOKEN_REVOKED");
  }
  if (row.status === "DELETION_PENDING") throw new V2HttpError(409, "ACCOUNT_DELETION_PENDING");
  if (row.status !== "ACTIVE") throw new V2HttpError(403, "ACCOUNT_NOT_ACTIVE");
  return {
    userId: String(row.user_id),
    username: String(row.username),
    displayName: String(row.display_name),
    avatarAvailable: Boolean(row.avatar_object_key),
  };
}

export async function runIdempotent(
  tx: any,
  request: Request,
  actorUserId: string,
  operation: string,
  validatedPayload: Record<string, unknown>,
  mutation: () => Promise<ServiceResult>,
): Promise<ServiceResult> {
  const idempotencyKey = requireIdempotencyKey(request);
  const requestHash = await sha256Hex(stableJson(validatedPayload));
  const inserted = await tx`
    INSERT INTO idempotency_records (
      user_id, operation, idempotency_key, request_hash,
      record_state, response_status, response_json, expires_at
    ) VALUES (
      ${actorUserId}::uuid, ${operation}, ${idempotencyKey}, ${requestHash},
      'IN_PROGRESS', NULL, NULL, now() + interval '24 hours'
    )
    ON CONFLICT (user_id, operation, idempotency_key) DO NOTHING
    RETURNING idempotency_key
  `;

  if (!inserted.length) {
    const [existing] = await tx`
      SELECT request_hash, record_state, response_status, response_json
      FROM idempotency_records
      WHERE user_id = ${actorUserId}::uuid
        AND operation = ${operation}
        AND idempotency_key = ${idempotencyKey}
        AND expires_at > now()
      FOR UPDATE
    `;
    if (!existing) throw new V2HttpError(409, "IDEMPOTENCY_RETRY_REQUIRED");
    if (String(existing.request_hash) !== requestHash) {
      throw new V2HttpError(409, "IDEMPOTENCY_KEY_REUSED");
    }
    if (existing.record_state !== "COMPLETED" || !existing.response_json) {
      throw new V2HttpError(409, "IDEMPOTENCY_REQUEST_IN_PROGRESS");
    }
    return {
      status: Number(existing.response_status),
      body: objectValue(existing.response_json),
    };
  }

  const result = await mutation();
  await tx`
    UPDATE idempotency_records
    SET record_state = 'COMPLETED', response_status = ${result.status},
        response_json = ${tx.json((result.storedBody ?? result.body) as any)},
        updated_at = now()
    WHERE user_id = ${actorUserId}::uuid
      AND operation = ${operation}
      AND idempotency_key = ${idempotencyKey}
  `;
  return result;
}

export async function insertOutbox(
  tx: any,
  event: {
    actorUserId: string;
    aggregateType: string;
    aggregateId: string;
    eventType: string;
    payload?: Record<string, unknown>;
    dedupeKey?: string;
  },
): Promise<void> {
  await tx`
    INSERT INTO outbox_events (
      actor_user_id, aggregate_type, aggregate_id, event_type, payload, dedupe_key
    ) VALUES (
      ${event.actorUserId}::uuid, ${event.aggregateType}, ${event.aggregateId}::uuid,
      ${event.eventType}, ${tx.json((event.payload ?? {}) as any)},
      ${event.dedupeKey ?? null}
    )
    ON CONFLICT (dedupe_key) WHERE dedupe_key IS NOT NULL DO NOTHING
  `;
}

export async function enforceRateLimit(
  sql: Sql,
  actorUserId: string,
  operation: string,
  maximum: number,
  window: "minute" | "day",
): Promise<void> {
  const principalHash = await sha256Hex(actorUserId);
  const [row] = window === "minute"
    ? await sql`
        INSERT INTO account_rate_limits (principal_hash, operation, window_start, request_count)
        VALUES (${principalHash}, ${operation}, date_trunc('minute', now()), 1)
        ON CONFLICT (principal_hash, operation, window_start)
        DO UPDATE SET request_count = account_rate_limits.request_count + 1
        RETURNING request_count
      `
    : await sql`
        INSERT INTO account_rate_limits (principal_hash, operation, window_start, request_count)
        VALUES (${principalHash}, ${operation}, date_trunc('day', now()), 1)
        ON CONFLICT (principal_hash, operation, window_start)
        DO UPDATE SET request_count = account_rate_limits.request_count + 1
        RETURNING request_count
      `;
  if (Number(row.request_count) > maximum) throw new V2HttpError(429, "RATE_LIMITED");
}

/**
 * A `date` column as "YYYY-MM-DD". The driver returns a Date at UTC midnight; String() of it would
 * give "Thu Dec 17 2026 00:00:00 GMT+0000 (...)".
 */
export function dateOnly(value: unknown): string | null {
  if (value === null || value === undefined) return null;
  if (value instanceof Date) return Number.isNaN(value.getTime()) ? null : value.toISOString().slice(0, 10);
  const text = String(value);
  return /^\d{4}-\d{2}-\d{2}/.test(text) ? text.slice(0, 10) : text;
}

export function encodeCursor(value: Record<string, string>): string {
  const bytes = new TextEncoder().encode(JSON.stringify(value));
  let binary = "";
  for (const byte of bytes) binary += String.fromCharCode(byte);
  return btoa(binary).replaceAll("+", "-").replaceAll("/", "_").replace(/=+$/u, "");
}

export function decodeCursor(value: string | null): Record<string, string> | null {
  if (!value) return null;
  if (!/^[A-Za-z0-9_-]{1,512}$/u.test(value)) throw new V2HttpError(400, "INVALID_CURSOR");
  try {
    const base64 = value.replaceAll("-", "+").replaceAll("_", "/");
    const binary = atob(base64.padEnd(Math.ceil(base64.length / 4) * 4, "="));
    const bytes = Uint8Array.from(binary, (character) => character.charCodeAt(0));
    const parsed = JSON.parse(new TextDecoder().decode(bytes));
    if (!parsed || typeof parsed !== "object" || Array.isArray(parsed)) throw new Error("cursor");
    return Object.fromEntries(
      Object.entries(parsed).map(([key, item]) => {
        if (typeof item !== "string") throw new Error("cursor");
        return [key, item];
      }),
    );
  } catch {
    throw new V2HttpError(400, "INVALID_CURSOR");
  }
}

export function pageSize(url: URL): number {
  const requested = Number(url.searchParams.get("limit") ?? 50);
  return Number.isSafeInteger(requested) && requested >= 1 && requested <= 100 ? requested : 50;
}

export async function safeJson(request: Request): Promise<unknown> {
  try {
    return await request.json();
  } catch {
    throw new V2HttpError(400, "INVALID_INPUT");
  }
}

export function jsonResult(result: ServiceResult, requestId: string): Response {
  return json(result.body, result.status, requestId);
}

export function json(body: unknown, status: number, requestId: string): Response {
  return new Response(JSON.stringify(body), {
    status,
    headers: {
      "Content-Type": "application/json",
      "X-Request-Id": requestId,
    },
  });
}

export function problem(error: V2HttpError, requestId: string): Response {
  return json({
    error: {
      code: error.code,
      message: userMessage(error.code),
      ...(error.details ? { details: error.details } : {}),
    },
    requestId,
  }, error.status, requestId);
}

export function requireFeature(enabled: string | undefined, code: string): void {
  if (enabled !== "true") throw new V2HttpError(503, code);
}

export function configuredLimit(value: string | undefined, fallback: number, maximum: number): number {
  const parsed = Number(value);
  return Number.isSafeInteger(parsed) && parsed > 0 && parsed <= maximum ? parsed : fallback;
}

export async function sha256Hex(value: string | Uint8Array): Promise<string> {
  const bytes = typeof value === "string" ? new TextEncoder().encode(value) : new Uint8Array(value);
  const digest = await crypto.subtle.digest("SHA-256", bytes);
  return [...new Uint8Array(digest)]
    .map((byte) => byte.toString(16).padStart(2, "0"))
    .join("");
}

export async function sha256Bytes(value: Uint8Array): Promise<Uint8Array> {
  return new Uint8Array(await crypto.subtle.digest("SHA-256", new Uint8Array(value)));
}

export function base64Url(value: Uint8Array): string {
  let binary = "";
  for (const byte of value) binary += String.fromCharCode(byte);
  return btoa(binary).replaceAll("+", "-").replaceAll("/", "_").replace(/=+$/u, "");
}

function requireIdempotencyKey(request: Request): string {
  const key = request.headers.get("Idempotency-Key")?.trim();
  if (!key || !/^[A-Za-z0-9._:-]{8,128}$/u.test(key)) {
    throw new V2HttpError(400, "IDEMPOTENCY_KEY_REQUIRED");
  }
  return key;
}

function stableJson(value: unknown): string {
  if (Array.isArray(value)) return `[${value.map(stableJson).join(",")}]`;
  if (value && typeof value === "object") {
    return `{${Object.entries(value as Record<string, unknown>)
      .sort(([left], [right]) => left.localeCompare(right))
      .map(([key, item]) => `${JSON.stringify(key)}:${stableJson(item)}`)
      .join(",")}}`;
  }
  return JSON.stringify(value);
}

function objectValue(value: unknown): Record<string, unknown> {
  if (value && typeof value === "object" && !Array.isArray(value)) {
    return value as Record<string, unknown>;
  }
  if (typeof value === "string") {
    try {
      const parsed = JSON.parse(value);
      return parsed && typeof parsed === "object" && !Array.isArray(parsed) ? parsed : {};
    } catch {
      return {};
    }
  }
  return {};
}

function userMessage(code: string): string {
  switch (code) {
    case "ACCOUNT_ACTIVATION_REQUIRED": return "Set up your Split Pay profile to continue.";
    case "ACCOUNT_DELETION_PENDING": return "This account is pending deletion.";
    case "ACCOUNT_NOT_ACTIVE": return "This account is not active.";
    case "FRIENDS_DISABLED": return "Friends are temporarily unavailable.";
    case "V2_EXPENSES_DISABLED": return "Authenticated expense saving is temporarily unavailable.";
    case "DATABASE_UNAVAILABLE": return "Split Pay services are temporarily unavailable.";
    case "RATE_LIMITED": return "Too many attempts. Try again later.";
    case "INVALID_EMAIL": return "Check the email address and try again.";
    case "EMAIL_CODE_INVALID": return "That code isn't right. Check it and try again.";
    case "EMAIL_CODE_EXPIRED": return "That code has expired. Ask for a new one.";
    case "EMAIL_SIGN_IN_DISABLED":
    case "EMAIL_SIGN_IN_NOT_CONFIGURED":
    case "EMAIL_SIGN_IN_UNAVAILABLE": return "Email sign-in is temporarily unavailable.";
    case "ACCOUNT_DISABLED": return "This account is disabled.";
    case "METHOD_NOT_ALLOWED": return "That method is not allowed here.";
    case "UNAUTHORIZED": return "This request is not authorized.";
    case "FEATURE_DISABLED": return "This feature is temporarily unavailable.";
    case "INVALID_CURSOR": return "That page cursor is invalid.";
    case "INVALID_INPUT": return "Check the request and try again.";
    case "IDEMPOTENCY_KEY_REQUIRED": return "A valid Idempotency-Key is required.";
    case "IDEMPOTENCY_KEY_REUSED": return "That Idempotency-Key was already used for another request.";
    case "IDEMPOTENCY_REQUEST_IN_PROGRESS":
    case "IDEMPOTENCY_RETRY_REQUIRED": return "The original request is still resolving. Retry shortly.";
    case "RELATIONSHIP_NOT_FOUND": return "That relationship is unavailable.";
    case "REQUEST_COOLDOWN_ACTIVE": return "Wait before sending another friend request.";
    case "FRIEND_LIMIT_REACHED": return "The Friends safety limit has been reached.";
    case "INVITE_UNAVAILABLE": return "This invitation is unavailable.";
    case "LINKED_PARTICIPANT_NOT_ELIGIBLE": return "One or more linked participants are no longer eligible.";
    case "INVALID_EXPENSE_PAYLOAD": return "The finalized expense is invalid.";
    case "SHARE_ID_CONFLICT": return "Could not create the share. Try again.";
    case "AVATAR_NOT_FOUND": return "Profile photo unavailable.";
    case "NOTHING_OWED": return "Your friend doesn't owe you anything right now.";
    case "REMINDER_TOO_SOON": return "You already reminded this friend today.";
    case "PAYMENT_EXCEEDS_BALANCE": return "That is more than is owed. Check the amount.";
    case "PAYMENT_NOT_FOUND": return "That payment is unavailable.";
    case "PAYMENT_ALREADY_RESOLVED": return "That payment was already confirmed or undone.";
    case "PAYMENT_ACTION_NOT_ALLOWED": return "You can't change that payment.";
    case "CONTACT_DISCOVERY_UNAVAILABLE": return "Finding friends from contacts is unavailable right now.";
    case "VERIFIED_EMAIL_REQUIRED": return "A verified email is needed to be found by friends.";
    case "PRO_REQUIRED": return "Receipt scan is part of Split Pay PRO.";
    case "FREE_LIMIT_REACHED": return "You've used this month's free Describe it uses. Get PRO for unlimited.";
    default: return "The request could not be completed.";
  }
}
