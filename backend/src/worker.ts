import legacyWorker, { handleRequest as handleLegacyRequest } from "./index.js";
import { handleV2Request } from "./v2/router";
import { runAccountMaintenance } from "./v2/account";
import { publicInviteLanding, runFriendsMaintenance } from "./friends/routes";
import { runActivityProjection } from "./v2/activity";
import { runExchangeRateRefresh } from "./v2/rates";
import { notifyOutbox, runPushDelivery } from "./v2/push";
import { database } from "./v2/platform";
import type { WorkerEnv } from "./v2/types";

export default {
  async fetch(
    request: Request,
    env: WorkerEnv,
    context?: { waitUntil(promise: Promise<unknown>): void },
  ): Promise<Response> {
    const url = new URL(request.url);
    const appLinks = androidAssetLinks(request, env);
    if (appLinks) return appLinks;
    const inviteLanding = publicInviteLanding(request);
    if (inviteLanding) return inviteLanding;
    if (url.pathname === "/health/deep" && request.method === "GET") return deepHealth(env);
    const v2Response = await handleV2Request(request, env, handleLegacyRequest);
    if (v2Response) {
      if (v2Response.ok && context && shouldProjectAfterMutation(request)) {
        context.waitUntil(runActivityProjection(env).catch(() => {
          console.error(JSON.stringify({ event: "activity_projection_retry_scheduled", code: "PROJECTION_FAILED" }));
        }));
      }
      if (v2Response.ok && context && shouldPushAfterMutation(request)) {
        // The cron sweeper sends anything this misses.
        context.waitUntil(notifyOutbox(env).catch(() => {
          console.error(JSON.stringify({ event: "push_delivery_retry_scheduled", code: "PUSH_NOTIFY_FAILED" }));
        }));
      }
      return v2Response;
    }

    const isLegacyAnonymousAiOrReceipt = request.method === "POST" &&
      ["/v1/expenses/interpret", "/v1/receipts/parse"].includes(url.pathname);
    if (isLegacyAnonymousAiOrReceipt && env.ALLOW_ANONYMOUS_AI_RECEIPT === "false") {
      const requestId = safeRequestId(request.headers.get("X-Request-Id"));
      return new Response(JSON.stringify({
        error: {
          code: "AUTHENTICATED_V2_REQUIRED",
          message: "Sign in with Google and update the app to continue.",
        },
        requestId,
      }), {
        status: 401,
        headers: {
          "Content-Type": "application/json",
          "X-Request-Id": requestId,
        },
      });
    }
    return legacyWorker.fetch(request, env);
  },
  async scheduled(controller: { cron?: string } | undefined, env: WorkerEnv): Promise<void> {
    // Every few minutes: catch up on projection and pushes. Hourly: everything else as well.
    // Jobs run side by side, so one failing job never stops the others.
    const frequent = controller?.cron === FREQUENT_CRON;
    const jobs: Array<[string, () => Promise<unknown>]> = [
      ["activity_projection", () => runActivityProjection(env)],
      ["push_delivery", () => runPushDelivery(env)],
    ];
    if (!frequent) {
      jobs.push(
        ["account_maintenance", () => runAccountMaintenance(env)],
        ["friends_maintenance", () => runFriendsMaintenance(env)],
        ["exchange_rates", () => runExchangeRateRefresh(env)],
      );
    }
    const started = Date.now();
    const results = await Promise.allSettled(jobs.map(([, job]) => job()));
    console.log(JSON.stringify({
      event: "maintenance_completed",
      cron: controller?.cron ?? null,
      durationMs: Date.now() - started,
      failed: jobs.filter((_, index) => results[index].status === "rejected").map(([name]) => name),
    }));
  },
  /** Outbox queue consumer: each message only wakes delivery, which claims rows itself. */
  async queue(batch: { messages: Array<{ ack(): void; retry(): void }> }, env: WorkerEnv): Promise<void> {
    try {
      await runPushDelivery(env);
      batch.messages.forEach((message) => message.ack());
    } catch {
      console.error(JSON.stringify({ event: "push_delivery_retry_scheduled", code: "QUEUE_DELIVERY_FAILED" }));
      batch.messages.forEach((message) => message.retry());
    }
  },
};

const FREQUENT_CRON = "*/5 * * * *";

function shouldPushAfterMutation(request: Request): boolean {
  if (request.method !== "POST") return false;
  const path = new URL(request.url).pathname;
  return path === "/v2/payments" ||
    /^\/v2\/payments\/[0-9a-f-]{36}\/not-received$/iu.test(path) ||
    /^\/v2\/balances\/[0-9a-f-]{36}\/reminders$/iu.test(path);
}

function shouldProjectAfterMutation(request: Request): boolean {
  if (request.method !== "POST") return false;
  const path = new URL(request.url).pathname;
  return path === "/v2/expenses" ||
    path === "/v2/friend-requests" ||
    path === "/v2/payments" ||
    /^\/v2\/payments\/[0-9a-f-]{36}\/(undo|confirm|not-received)$/iu.test(path) ||
    /^\/v2\/friend-requests\/[0-9a-f-]{36}\/accept$/iu.test(path) ||
    /^\/v2\/friend-invites\/[A-Za-z0-9_-]{43}\/accept$/u.test(path);
}

const HEALTH_TIMEOUT_MS = 2_000;

/**
 * Uptime check that touches both databases, each with a short timeout. Returns 503 when a
 * configured database does not answer, so an external monitor catches outages quickly.
 */
export async function deepHealth(env: WorkerEnv): Promise<Response> {
  const checks: Record<string, "ok" | "unavailable" | "not_configured"> = {};
  const withTimeout = <T>(work: Promise<T>) => Promise.race([
    work,
    new Promise<never>((_, reject) => setTimeout(() => reject(new Error("timeout")), HEALTH_TIMEOUT_MS)),
  ]);
  if (env.HYPERDRIVE?.connectionString) {
    let sql: ReturnType<typeof database> | undefined;
    try {
      sql = database(env, 1);
      await withTimeout(sql`SELECT 1`);
      checks.postgres = "ok";
    } catch {
      checks.postgres = "unavailable";
    } finally {
      if (sql) await sql.end({ timeout: 1 }).catch(() => undefined);
    }
  } else {
    checks.postgres = "not_configured";
  }
  const d1 = env.EXPENSES_DB as { prepare?: (query: string) => { first: () => Promise<unknown> } } | undefined;
  if (d1?.prepare) {
    try {
      await withTimeout(d1.prepare("SELECT 1").first());
      checks.d1 = "ok";
    } catch {
      checks.d1 = "unavailable";
    }
  } else {
    checks.d1 = "not_configured";
  }
  const healthy = !Object.values(checks).includes("unavailable");
  return new Response(JSON.stringify({ status: healthy ? "ok" : "degraded", checks }), {
    status: healthy ? 200 : 503,
    headers: { "Content-Type": "application/json", "Cache-Control": "no-store" },
  });
}

export function androidAssetLinks(request: Request, env: WorkerEnv): Response | null {
  const url = new URL(request.url);
  if (url.pathname !== "/.well-known/assetlinks.json") return null;
  if (request.method !== "GET" && request.method !== "HEAD") {
    return new Response(null, { status: 405, headers: { Allow: "GET, HEAD" } });
  }
  const packageName = env.ANDROID_APP_LINKS_PACKAGE_NAME;
  const fingerprints = env.ANDROID_APP_LINKS_SHA256_CERT_FINGERPRINTS
    ?.split(",")
    .map((value) => value.trim().toUpperCase())
    .filter((value) => /^(?:[0-9A-F]{2}:){31}[0-9A-F]{2}$/u.test(value));
  if (!packageName || !/^[A-Za-z][A-Za-z0-9_.]{2,254}$/u.test(packageName) || !fingerprints?.length) {
    return new Response(JSON.stringify({ error: "APP_LINKS_NOT_CONFIGURED" }), {
      status: 503,
      headers: { "Content-Type": "application/json; charset=utf-8", "Cache-Control": "no-store" },
    });
  }
  const body = JSON.stringify([{
    relation: ["delegate_permission/common.handle_all_urls"],
    target: {
      namespace: "android_app",
      package_name: packageName,
      sha256_cert_fingerprints: fingerprints,
    },
  }]);
  return new Response(request.method === "HEAD" ? null : body, {
    status: 200,
    headers: {
      "Content-Type": "application/json; charset=utf-8",
      "Cache-Control": "public, max-age=3600",
    },
  });
}

function safeRequestId(candidate: string | null): string {
  return candidate && /^[A-Za-z0-9._:-]{1,128}$/u.test(candidate)
    ? candidate
    : `worker-${crypto.randomUUID()}`;
}
