import type { Sql } from "postgres";
import {
  configuredLimit,
  database,
  json,
  problem,
  requireActiveAccount,
  requireFeature,
  sha256Hex,
  V2HttpError,
} from "./platform";
import type { VerifiedIdentity, WorkerEnv } from "./types";

// Phase 7a: PRO and the free Describe it allowance. The Worker decides, never the app, because
// receipt scan and Describe it both cost OpenAI money. Everything else in Split Pay stays free.

export const ENTITLEMENTS_PATH = "/v2/entitlements";
export const DEFAULT_FREE_DESCRIBES_PER_MONTH = 5;
/** The first Describe it call of a session plus up to 10 clarification turns. */
export const MAX_CALLS_PER_DESCRIBE_SESSION = 11;

const RECEIPT_PATH = "/v1/receipts/parse";
const DESCRIBE_PATH = "/v1/expenses/interpret";
/** Same rule as the legacy interpreter's sessionId check. */
const SESSION_ID = /^[0-9A-Za-z._:-]{1,96}$/u;

export function isEntitlementsPath(path: string): boolean {
  return path === ENTITLEMENTS_PATH;
}

/** Only `PRO_GATING_ENABLED = "true"` turns gating on, so app versions without a PRO screen keep working. */
export function proGatingEnabled(env: WorkerEnv): boolean {
  return env.PRO_GATING_ENABLED === "true";
}

export interface ProStatus {
  active: boolean;
  source: "MANUAL" | "REVENUECAT" | null;
  productId: string | null;
  expiresAt: Date | null;
}

export type DescribeUse = "NEW" | "CONTINUED" | "MONTHLY_LIMIT" | "SESSION_LIMIT";

export interface EntitlementStore {
  proStatus(userId: string, now: Date): Promise<ProStatus>;
  describesUsed(userId: string, periodStart: string): Promise<number>;
  /**
   * Atomically records one Describe it call. A new session takes one of the month's free uses
   * (or is refused at the limit); a known session counts the call (or is refused at the cap).
   */
  useDescribe(
    userId: string,
    periodStart: string,
    sessionKey: string,
    monthlyLimit: number,
    sessionCap: number,
  ): Promise<DescribeUse>;
  /** Gives back a call whose AI work failed, so a failure never costs a use. */
  refundDescribe(userId: string, periodStart: string, sessionKey: string, use: "NEW" | "CONTINUED"): Promise<void>;
}

export interface EntitlementDependencies {
  store: EntitlementStore;
  userId: string;
  now: Date;
}

type Forward = (request: Request) => Promise<Response>;

/** The first day of `now`'s UTC calendar month, as YYYY-MM-DD. */
export function periodStart(now: Date): string {
  return `${now.getUTCFullYear()}-${String(now.getUTCMonth() + 1).padStart(2, "0")}-01`;
}

/** When the month's free uses come back: the first instant of the next UTC month. */
export function periodEnd(now: Date): Date {
  return new Date(Date.UTC(now.getUTCFullYear(), now.getUTCMonth() + 1, 1));
}

export function freeDescribesPerMonth(env: WorkerEnv): number {
  return configuredLimit(env.FREE_DESCRIBES_PER_MONTH, DEFAULT_FREE_DESCRIBES_PER_MONTH, 1000);
}

export async function entitlementSummary(env: WorkerEnv, deps: EntitlementDependencies): Promise<Record<string, unknown>> {
  const gatingEnabled = proGatingEnabled(env);
  const pro = await deps.store.proStatus(deps.userId, deps.now);
  const limit = freeDescribesPerMonth(env);
  const used = await deps.store.describesUsed(deps.userId, periodStart(deps.now));
  const unlimited = !gatingEnabled || pro.active;
  return {
    gatingEnabled,
    pro: {
      active: pro.active,
      source: pro.source,
      productId: pro.productId,
      expiresAt: pro.expiresAt?.toISOString() ?? null,
    },
    scan: { allowed: unlimited },
    describe: {
      freePerMonth: limit,
      usedThisMonth: used,
      remaining: unlimited ? null : Math.max(0, limit - used),
      resetsAt: periodEnd(deps.now).toISOString(),
    },
  };
}

/**
 * Runs a paid AI request (`legacyPath` is where the router sends it) only when the account may:
 * receipt scan needs PRO; Describe it is free up to the monthly allowance, then needs PRO.
 */
export async function guardPaidAi(
  request: Request,
  legacyPath: string,
  env: WorkerEnv,
  deps: EntitlementDependencies,
  forward: Forward,
): Promise<Response> {
  const pro = await deps.store.proStatus(deps.userId, deps.now);
  if (pro.active) return forward(request);

  if (legacyPath === RECEIPT_PATH) throw new V2HttpError(402, "PRO_REQUIRED", { feature: "SCAN" });
  if (legacyPath !== DESCRIBE_PATH) return forward(request);

  const sessionId = await describeSessionId(request);
  const sessionKey = await sha256Hex(sessionId);
  const period = periodStart(deps.now);
  const limit = freeDescribesPerMonth(env);
  const use = await deps.store.useDescribe(deps.userId, period, sessionKey, limit, MAX_CALLS_PER_DESCRIBE_SESSION);
  if (use === "MONTHLY_LIMIT") {
    throw new V2HttpError(402, "FREE_LIMIT_REACHED", {
      feature: "DESCRIBE",
      freePerMonth: limit,
      resetsAt: periodEnd(deps.now).toISOString(),
    });
  }
  if (use === "SESSION_LIMIT") throw new V2HttpError(429, "RATE_LIMITED");

  let response: Response;
  try {
    response = await forward(request);
  } catch (error) {
    await deps.store.refundDescribe(deps.userId, period, sessionKey, use);
    throw error;
  }
  if (!response.ok) await deps.store.refundDescribe(deps.userId, period, sessionKey, use);
  return response;
}

async function describeSessionId(request: Request): Promise<string> {
  let payload: unknown;
  try {
    payload = await request.clone().json();
  } catch {
    throw new V2HttpError(400, "INVALID_INPUT");
  }
  const sessionId = (payload as { sessionId?: unknown } | null)?.sessionId;
  if (typeof sessionId !== "string" || !SESSION_ID.test(sessionId)) throw new V2HttpError(400, "INVALID_INPUT");
  return sessionId;
}

// ---------------------------------------------------------------------------------------------
// HTTP

export async function handleEntitlementsRequest(
  request: Request,
  env: WorkerEnv,
  identity: VerifiedIdentity,
  requestId: string,
): Promise<Response> {
  let sql: Sql | undefined;
  try {
    requireFeature(env.ACCOUNT_FOUNDATION_ENABLED, "ACCOUNT_FOUNDATION_DISABLED");
    if (request.method !== "GET") throw new V2HttpError(405, "METHOD_NOT_ALLOWED");
    sql = database(env);
    const account = await requireActiveAccount(sql, identity);
    const body = await entitlementSummary(env, { store: postgresEntitlementStore(sql), userId: account.userId, now: new Date() });
    return json(body, 200, requestId);
  } catch (error) {
    if (error instanceof V2HttpError) return problem(error, requestId);
    console.error(JSON.stringify({ event: "entitlements_request_failed", requestId, status: 500, code: "INTERNAL_ERROR" }));
    return problem(new V2HttpError(500, "INTERNAL_ERROR"), requestId);
  } finally {
    if (sql) await sql.end();
  }
}

/** The router's path for `/v2/ai/jobs` and `/v2/receipts/parse` while PRO gating is on. */
export async function handleGuardedAiRequest(
  request: Request,
  legacyPath: string,
  env: WorkerEnv,
  identity: VerifiedIdentity,
  requestId: string,
  forward: Forward,
): Promise<Response> {
  let sql: Sql | undefined;
  try {
    requireFeature(env.ACCOUNT_FOUNDATION_ENABLED, "ACCOUNT_FOUNDATION_DISABLED");
    sql = database(env);
    const account = await requireActiveAccount(sql, identity);
    return await guardPaidAi(request, legacyPath, env, {
      store: postgresEntitlementStore(sql),
      userId: account.userId,
      now: new Date(),
    }, forward);
  } catch (error) {
    if (error instanceof V2HttpError) return problem(error, requestId);
    console.error(JSON.stringify({ event: "paid_ai_guard_failed", requestId, status: 500, code: "INTERNAL_ERROR" }));
    return problem(new V2HttpError(500, "INTERNAL_ERROR"), requestId);
  } finally {
    if (sql) await sql.end();
  }
}

// ---------------------------------------------------------------------------------------------
// Postgres

export function postgresEntitlementStore(sql: Sql | any): EntitlementStore {
  return {
    async proStatus(userId, now) {
      // A manual grant and a store purchase are separate rows: the one that lasts longest wins.
      const [row] = await sql`
        SELECT status, source, product_id, expires_at
        FROM entitlements
        WHERE user_id = ${userId}::uuid AND entitlement_key = 'pro'
        ORDER BY (status = 'ACTIVE' AND (expires_at IS NULL OR expires_at > ${now})) DESC,
                 expires_at DESC NULLS FIRST
        LIMIT 1
      `;
      if (!row) return { active: false, source: null, productId: null, expiresAt: null };
      const expiresAt = row.expires_at ? new Date(row.expires_at) : null;
      return {
        active: row.status === "ACTIVE" && (expiresAt === null || expiresAt.getTime() > now.getTime()),
        source: row.source,
        productId: row.product_id ?? null,
        expiresAt,
      };
    },

    async describesUsed(userId, period) {
      const [row] = await sql`
        SELECT count(*)::int AS used
        FROM ai_usage_sessions
        WHERE user_id = ${userId}::uuid AND operation = 'DESCRIBE' AND period_start = ${period}::date
      `;
      return Number(row?.used ?? 0);
    },

    async useDescribe(userId, period, sessionKey, monthlyLimit, sessionCap) {
      return sql.begin(async (tx: any) => {
        // One person's calls queue here, so two new sessions at once can't both take the last use.
        await tx`SELECT pg_advisory_xact_lock(hashtext(${`ai_usage:${userId}`}))`;
        const [existing] = await tx`
          SELECT call_count FROM ai_usage_sessions
          WHERE user_id = ${userId}::uuid AND operation = 'DESCRIBE'
            AND period_start = ${period}::date AND session_key = ${sessionKey}
        `;
        if (existing) {
          if (Number(existing.call_count) >= sessionCap) return "SESSION_LIMIT";
          await tx`
            UPDATE ai_usage_sessions SET call_count = call_count + 1
            WHERE user_id = ${userId}::uuid AND operation = 'DESCRIBE'
              AND period_start = ${period}::date AND session_key = ${sessionKey}
          `;
          return "CONTINUED";
        }
        const [count] = await tx`
          SELECT count(*)::int AS used FROM ai_usage_sessions
          WHERE user_id = ${userId}::uuid AND operation = 'DESCRIBE' AND period_start = ${period}::date
        `;
        if (Number(count.used) >= monthlyLimit) return "MONTHLY_LIMIT";
        await tx`
          INSERT INTO ai_usage_sessions (user_id, operation, period_start, session_key)
          VALUES (${userId}::uuid, 'DESCRIBE', ${period}::date, ${sessionKey})
        `;
        return "NEW";
      });
    },

    async refundDescribe(userId, period, sessionKey, use) {
      if (use === "NEW") {
        await sql`
          DELETE FROM ai_usage_sessions
          WHERE user_id = ${userId}::uuid AND operation = 'DESCRIBE'
            AND period_start = ${period}::date AND session_key = ${sessionKey}
        `;
      } else {
        await sql`
          UPDATE ai_usage_sessions SET call_count = GREATEST(call_count - 1, 0)
          WHERE user_id = ${userId}::uuid AND operation = 'DESCRIBE'
            AND period_start = ${period}::date AND session_key = ${sessionKey}
        `;
      }
    },
  };
}
