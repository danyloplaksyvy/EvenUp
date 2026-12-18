import type { Sql } from "postgres";
import { database, json, problem, sha256Hex, V2HttpError } from "./platform";
import type { WorkerEnv } from "./types";

// Phase 7e: RevenueCat tells the Worker about Google Play purchases. The app never says "I am
// PRO"; only these server-to-server events (and manual grants) write the PRO rows.
//
// RevenueCat sends the Authorization header configured in its dashboard; it must equal
// `Bearer <REVENUECAT_WEBHOOK_SECRET>`. The app identifies itself to RevenueCat with the Split
// Pay account id, so app_user_id is our users.id; anonymous RevenueCat ids match nobody.

export const REVENUECAT_WEBHOOK_PATH = "/v2/webhooks/revenuecat";
export const DEFAULT_PRO_ENTITLEMENT_ID = "pro";
export const DEFAULT_TRIP_PASS_PRODUCT_ID = "pro_trip_pass";
export const TRIP_PASS_DAYS = 30;

const UUID = /^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/iu;
const DAY_MS = 24 * 60 * 60 * 1000;

/** Events after which the buyer has PRO until expiration_at_ms (null: no end). */
const GRANTING = new Set([
  "INITIAL_PURCHASE",
  "RENEWAL",
  "UNCANCELLATION",
  "NON_RENEWING_PURCHASE",
  "PRODUCT_CHANGE",
  "SUBSCRIPTION_EXTENDED",
  "TEMPORARY_ENTITLEMENT_GRANT",
  "REFUND_REVERSED",
  // Auto-renew turned off, or a refund: PRO lasts until expiration_at_ms, which RevenueCat moves
  // to the refund time for a refund.
  "CANCELLATION",
  // Play's grace period: expiration_at_ms already covers it.
  "BILLING_ISSUE",
]);

export function isRevenueCatWebhookPath(path: string): boolean {
  return path === REVENUECAT_WEBHOOK_PATH;
}

export interface RevenueCatEvent {
  id: string;
  type: string;
  appUserId: string | null;
  productId: string | null;
  entitlementIds: string[] | null;
  environment: "SANDBOX" | "PRODUCTION" | null;
  eventAt: Date;
  purchasedAt: Date | null;
  expiresAt: Date | null;
  transferredFrom: string[];
  transferredTo: string[];
}

/** What one event does to the PRO rows (source REVENUECAT). */
export type ProChange =
  | { kind: "NONE"; reason: string }
  | { kind: "GRANT"; userId: string; productId: string | null; expiresAt: Date | null; extend: boolean; eventAt: Date }
  | { kind: "EXPIRE"; userId: string; eventAt: Date }
  | { kind: "TRANSFER"; from: string[]; to: string; eventAt: Date };

export interface RevenueCatConfig {
  entitlementId: string;
  tripPassProductId: string;
  allowSandbox: boolean;
}

export function revenueCatConfig(env: WorkerEnv): RevenueCatConfig {
  return {
    entitlementId: env.REVENUECAT_ENTITLEMENT_ID?.trim() || DEFAULT_PRO_ENTITLEMENT_ID,
    tripPassProductId: env.REVENUECAT_TRIP_PASS_PRODUCT_ID?.trim() || DEFAULT_TRIP_PASS_PRODUCT_ID,
    allowSandbox: env.REVENUECAT_ALLOW_SANDBOX === "true",
  };
}

/** Reads RevenueCat's webhook body; anything malformed is a 400 so RevenueCat shows it failed. */
export function parseRevenueCatEvent(body: unknown): RevenueCatEvent {
  const event = (body as { event?: Record<string, unknown> } | null)?.event;
  if (!event || typeof event !== "object") throw new V2HttpError(400, "INVALID_INPUT");
  const id = event.id;
  const type = event.type;
  if (typeof id !== "string" || id.length === 0 || id.length > 200 || typeof type !== "string") {
    throw new V2HttpError(400, "INVALID_INPUT");
  }
  return {
    id,
    type,
    appUserId: typeof event.app_user_id === "string" ? event.app_user_id : null,
    productId: typeof event.product_id === "string" ? event.product_id : null,
    entitlementIds: Array.isArray(event.entitlement_ids)
      ? event.entitlement_ids.filter((value): value is string => typeof value === "string")
      : null,
    environment: event.environment === "SANDBOX" || event.environment === "PRODUCTION" ? event.environment : null,
    eventAt: millis(event.event_timestamp_ms) ?? new Date(0),
    purchasedAt: millis(event.purchased_at_ms),
    expiresAt: millis(event.expiration_at_ms),
    transferredFrom: strings(event.transferred_from),
    transferredTo: strings(event.transferred_to),
  };
}

/** The rule, kept free of HTTP and SQL so it is easy to test. */
export function proChangeFor(event: RevenueCatEvent, config: RevenueCatConfig): ProChange {
  if (event.type === "TEST") return { kind: "NONE", reason: "TEST" };
  if (event.environment === "SANDBOX" && !config.allowSandbox) return { kind: "NONE", reason: "SANDBOX" };

  if (event.type === "TRANSFER") {
    const to = event.transferredTo.find((id) => UUID.test(id));
    const from = event.transferredFrom.filter((id) => UUID.test(id));
    if (!to || from.length === 0) return { kind: "NONE", reason: "NO_ACCOUNT" };
    return { kind: "TRANSFER", from, to: to.toLowerCase(), eventAt: event.eventAt };
  }

  // Events for other entitlements (none today) leave PRO alone. The trip pass counts by its
  // product id, whether or not it is attached to the entitlement in RevenueCat.
  const tripPass = event.productId === config.tripPassProductId;
  if (!tripPass && event.entitlementIds && !event.entitlementIds.includes(config.entitlementId)) {
    return { kind: "NONE", reason: "OTHER_ENTITLEMENT" };
  }
  const userId = event.appUserId;
  if (!userId || !UUID.test(userId)) return { kind: "NONE", reason: "NO_ACCOUNT" };

  if (event.type === "EXPIRATION") return { kind: "EXPIRE", userId: userId.toLowerCase(), eventAt: event.eventAt };
  if (!GRANTING.has(event.type)) return { kind: "NONE", reason: "IGNORED_TYPE" };

  // The trip pass is a one-time Play product, so Play gives it no end: it lasts 30 days from
  // purchase, and a second pass bought while one is running adds 30 more.
  if (tripPass && event.type === "CANCELLATION") {
    // A refunded trip pass ends now.
    return { kind: "EXPIRE", userId: userId.toLowerCase(), eventAt: event.eventAt };
  }
  const expiresAt = tripPass && event.expiresAt === null
    ? new Date((event.purchasedAt ?? event.eventAt).getTime() + TRIP_PASS_DAYS * DAY_MS)
    : event.expiresAt;
  return {
    kind: "GRANT",
    userId: userId.toLowerCase(),
    productId: event.productId,
    expiresAt,
    extend: tripPass && event.expiresAt === null,
    eventAt: event.eventAt,
  };
}

export interface RevenueCatStore {
  /** Records the event id; false when it was already applied (RevenueCat retried it). */
  claimEvent(eventId: string): Promise<boolean>;
  apply(change: ProChange, now: Date): Promise<void>;
  /** Undoes claimEvent when apply failed, so RevenueCat's retry is applied. */
  releaseEvent(eventId: string): Promise<void>;
}

export interface RevenueCatDependencies {
  store: RevenueCatStore;
  now: Date;
}

export async function revenueCatWebhook(
  request: Request,
  env: WorkerEnv,
  deps: RevenueCatDependencies,
): Promise<Record<string, unknown>> {
  if (request.method !== "POST") throw new V2HttpError(405, "METHOD_NOT_ALLOWED");
  await requireWebhookSecret(request, env);
  let body: unknown;
  try {
    body = await request.json();
  } catch {
    throw new V2HttpError(400, "INVALID_INPUT");
  }
  const event = parseRevenueCatEvent(body);
  const change = proChangeFor(event, revenueCatConfig(env));
  if (change.kind === "NONE") return { applied: false, reason: change.reason };
  if (!(await deps.store.claimEvent(event.id))) return { applied: false, reason: "DUPLICATE" };
  try {
    await deps.store.apply(change, deps.now);
  } catch (error) {
    await deps.store.releaseEvent(event.id);
    throw error;
  }
  return { applied: true };
}

async function requireWebhookSecret(request: Request, env: WorkerEnv): Promise<void> {
  const secret = env.REVENUECAT_WEBHOOK_SECRET;
  // Without a secret the route is off: nobody could tell RevenueCat from anyone else.
  if (!secret) throw new V2HttpError(503, "FEATURE_DISABLED");
  const given = request.headers.get("Authorization") ?? "";
  // Compare digests so the time taken says nothing about how much of the secret matched.
  const [expected, actual] = await Promise.all([sha256Hex(`Bearer ${secret}`), sha256Hex(given)]);
  let difference = 0;
  for (let index = 0; index < expected.length; index += 1) {
    difference |= expected.charCodeAt(index) ^ actual.charCodeAt(index);
  }
  if (difference !== 0) throw new V2HttpError(401, "UNAUTHORIZED");
}

export async function handleRevenueCatWebhook(request: Request, env: WorkerEnv, requestId: string): Promise<Response> {
  let sql: Sql | undefined;
  try {
    // Fail closed before touching the database when the secret is missing or wrong.
    if (request.method === "POST") await requireWebhookSecret(request.clone(), env);
    sql = database(env);
    const body = await revenueCatWebhook(request, env, { store: postgresRevenueCatStore(sql), now: new Date() });
    return json(body, 200, requestId);
  } catch (error) {
    if (error instanceof V2HttpError) return problem(error, requestId);
    console.error(JSON.stringify({ event: "revenuecat_webhook_failed", requestId, status: 500, code: "INTERNAL_ERROR" }));
    return problem(new V2HttpError(500, "INTERNAL_ERROR"), requestId);
  } finally {
    if (sql) await sql.end();
  }
}

// ---------------------------------------------------------------------------------------------
// Postgres

export function postgresRevenueCatStore(sql: Sql | any): RevenueCatStore {
  return {
    async claimEvent(eventId) {
      const rows = await sql`
        INSERT INTO revenuecat_events (event_id) VALUES (${eventId})
        ON CONFLICT (event_id) DO NOTHING
        RETURNING event_id
      `;
      return rows.length === 1;
    },

    async releaseEvent(eventId) {
      await sql`DELETE FROM revenuecat_events WHERE event_id = ${eventId}`;
    },

    async apply(change, now) {
      switch (change.kind) {
        case "NONE":
          return;
        case "GRANT":
          await grant(sql, change.userId, change.productId, change.expiresAt, change.extend, change.eventAt, now);
          return;
        case "EXPIRE":
          await sql`
            UPDATE entitlements
            SET status = 'EXPIRED', expires_at = LEAST(coalesce(expires_at, ${now}), ${now}),
                event_at = ${change.eventAt}, updated_at = now()
            WHERE user_id = ${change.userId}::uuid AND entitlement_key = 'pro' AND source = 'REVENUECAT'
              AND (event_at IS NULL OR event_at <= ${change.eventAt})
          `;
          return;
        case "TRANSFER":
          await sql.begin(async (tx: any) => {
            const [best] = await tx`
              SELECT product_id, expires_at FROM entitlements
              WHERE user_id = ANY(${change.from}::uuid[]) AND entitlement_key = 'pro' AND source = 'REVENUECAT'
                AND status = 'ACTIVE' AND (expires_at IS NULL OR expires_at > ${now})
              ORDER BY expires_at DESC NULLS FIRST
              LIMIT 1
            `;
            await tx`
              UPDATE entitlements
              SET status = 'EXPIRED', event_at = ${change.eventAt}, updated_at = now()
              WHERE user_id = ANY(${change.from}::uuid[]) AND entitlement_key = 'pro' AND source = 'REVENUECAT'
            `;
            if (best) {
              await grant(tx, change.to, best.product_id ?? null, best.expires_at ? new Date(best.expires_at) : null, false, change.eventAt, now);
            }
          });
          return;
      }
    },
  };
}

async function grant(
  sql: any,
  userId: string,
  productId: string | null,
  expiresAt: Date | null,
  extend: boolean,
  eventAt: Date,
  now: Date,
): Promise<void> {
  // Only accounts that exist get a row; a deleted account's late renewal is dropped.
  // A trip pass bought while PRO is still running starts when the current period ends.
  const passLength = extend && expiresAt ? Math.max(0, expiresAt.getTime() - eventAt.getTime()) : 0;
  await sql`
    INSERT INTO entitlements (user_id, entitlement_key, status, source, product_id, expires_at, event_at, updated_at)
    SELECT id, 'pro', 'ACTIVE', 'REVENUECAT', ${productId}, ${expiresAt}, ${eventAt}, now()
    FROM users WHERE id = ${userId}::uuid
    ON CONFLICT (user_id, entitlement_key, source) DO UPDATE
      SET status = 'ACTIVE',
          product_id = EXCLUDED.product_id,
          expires_at = CASE
            WHEN ${extend} AND entitlements.status = 'ACTIVE' AND entitlements.expires_at > ${now}
              THEN entitlements.expires_at + make_interval(secs => ${passLength / 1000})
            ELSE EXCLUDED.expires_at
          END,
          event_at = EXCLUDED.event_at,
          updated_at = now()
      WHERE entitlements.event_at IS NULL OR entitlements.event_at <= EXCLUDED.event_at
  `;
}

function millis(value: unknown): Date | null {
  return typeof value === "number" && Number.isFinite(value) && value > 0 ? new Date(value) : null;
}

function strings(value: unknown): string[] {
  return Array.isArray(value) ? value.filter((item): item is string => typeof item === "string") : [];
}
