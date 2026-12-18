import assert from "node:assert/strict";
import test from "node:test";
import {
  entitlementSummary,
  guardPaidAi,
  MAX_CALLS_PER_DESCRIBE_SESSION,
  periodEnd,
  periodStart,
  type DescribeUse,
  type EntitlementStore,
  type ProStatus,
} from "../../src/v2/entitlements";
import { handleV2Request, type V2RouterDependencies } from "../../src/v2/router";
import { V2HttpError } from "../../src/v2/platform";
import type { WorkerEnv } from "../../src/v2/types";

const NOW = new Date("2026-12-18T10:00:00Z");
const RECEIPT = "/v1/receipts/parse";
const DESCRIBE = "/v1/expenses/interpret";
const GATED: WorkerEnv = { PRO_GATING_ENABLED: "true", FREE_DESCRIBES_PER_MONTH: "2" };

class MemoryStore implements EntitlementStore {
  pro: ProStatus = { active: false, source: null, productId: null, expiresAt: null };
  sessions = new Map<string, number>();
  refunds: Array<"NEW" | "CONTINUED"> = [];

  async proStatus(): Promise<ProStatus> { return this.pro; }
  async describesUsed(): Promise<number> { return this.sessions.size; }
  async useDescribe(_u: string, _p: string, key: string, limit: number, cap: number): Promise<DescribeUse> {
    const calls = this.sessions.get(key);
    if (calls !== undefined) {
      if (calls >= cap) return "SESSION_LIMIT";
      this.sessions.set(key, calls + 1);
      return "CONTINUED";
    }
    if (this.sessions.size >= limit) return "MONTHLY_LIMIT";
    this.sessions.set(key, 1);
    return "NEW";
  }
  async refundDescribe(_u: string, _p: string, key: string, use: "NEW" | "CONTINUED"): Promise<void> {
    this.refunds.push(use);
    if (use === "NEW") this.sessions.delete(key);
    else this.sessions.set(key, (this.sessions.get(key) ?? 1) - 1);
  }
}

function describe(sessionId: unknown = "session-1"): Request {
  return new Request("https://example.test/v2/ai/jobs", {
    method: "POST",
    body: JSON.stringify({ schemaVersion: 1, sessionId, requestId: "r1", description: "Pizza 30" }),
  });
}

function receipt(): Request {
  return new Request("https://example.test/v2/receipts/parse", { method: "POST", body: "{}" });
}

async function rejection(run: Promise<unknown>): Promise<V2HttpError> {
  try {
    await run;
  } catch (error) {
    assert.ok(error instanceof V2HttpError);
    return error;
  }
  assert.fail("expected a rejection");
}

const ok = async () => Response.json({ ok: true });

test("the period is the UTC calendar month", () => {
  assert.equal(periodStart(new Date("2026-12-31T23:59:59Z")), "2026-12-01");
  assert.equal(periodEnd(new Date("2026-12-31T23:59:59Z")).toISOString(), "2027-01-01T00:00:00.000Z");
  assert.equal(periodStart(new Date("2027-01-01T00:00:00Z")), "2027-01-01");
});

test("receipt scan needs PRO", async () => {
  const store = new MemoryStore();
  let forwarded = 0;
  const error = await rejection(guardPaidAi(receipt(), RECEIPT, GATED, { store, userId: "u", now: NOW }, async () => {
    forwarded += 1;
    return Response.json({});
  }));
  assert.equal(error.status, 402);
  assert.equal(error.code, "PRO_REQUIRED");
  assert.equal(forwarded, 0, "no AI work starts without PRO");

  store.pro = { active: true, source: "MANUAL", productId: null, expiresAt: null };
  const response = await guardPaidAi(receipt(), RECEIPT, GATED, { store, userId: "u", now: NOW }, ok);
  assert.equal(response.status, 200);
});

test("free accounts get the monthly Describe it allowance, then need PRO", async () => {
  const store = new MemoryStore();
  const deps = { store, userId: "u", now: NOW };
  assert.equal((await guardPaidAi(describe("a"), DESCRIBE, GATED, deps, ok)).status, 200);
  assert.equal((await guardPaidAi(describe("b"), DESCRIBE, GATED, deps, ok)).status, 200);
  const error = await rejection(guardPaidAi(describe("c"), DESCRIBE, GATED, deps, ok));
  assert.equal(error.status, 402);
  assert.equal(error.code, "FREE_LIMIT_REACHED");
  assert.deepEqual(error.details, { feature: "DESCRIBE", freePerMonth: 2, resetsAt: "2027-01-01T00:00:00.000Z" });

  store.pro = { active: true, source: "MANUAL", productId: null, expiresAt: null };
  assert.equal((await guardPaidAi(describe("c"), DESCRIBE, GATED, deps, ok)).status, 200, "PRO is unlimited");
  assert.equal(store.sessions.size, 2, "PRO calls are not counted");
});

test("clarification calls in the same session cost no extra use, up to the session cap", async () => {
  const store = new MemoryStore();
  const deps = { store, userId: "u", now: NOW };
  for (let call = 0; call < MAX_CALLS_PER_DESCRIBE_SESSION; call += 1) {
    assert.equal((await guardPaidAi(describe("a"), DESCRIBE, GATED, deps, ok)).status, 200);
  }
  assert.equal(store.sessions.size, 1);
  const error = await rejection(guardPaidAi(describe("a"), DESCRIBE, GATED, deps, ok));
  assert.equal(error.status, 429);
});

test("a failed Describe it call gives its use back", async () => {
  const store = new MemoryStore();
  const deps = { store, userId: "u", now: NOW };
  const failed = await guardPaidAi(describe("a"), DESCRIBE, GATED, deps, async () => Response.json({}, { status: 502 }));
  assert.equal(failed.status, 502);
  assert.equal(store.sessions.size, 0);

  await rejection(guardPaidAi(describe("b"), DESCRIBE, GATED, deps, async () => {
    throw new V2HttpError(500, "INTERNAL_ERROR");
  }));
  assert.equal(store.sessions.size, 0);
  assert.deepEqual(store.refunds, ["NEW", "NEW"]);
});

test("Describe it without a valid sessionId is refused before any AI work", async () => {
  const store = new MemoryStore();
  for (const body of [describe(42), describe("bad id with spaces"), describe("x".repeat(97))]) {
    const error = await rejection(guardPaidAi(body, DESCRIBE, GATED, { store, userId: "u", now: NOW }, ok));
    assert.equal(error.code, "INVALID_INPUT");
  }
  const notJson = new Request("https://example.test/v2/ai/jobs", { method: "POST", body: "{" });
  assert.equal((await rejection(guardPaidAi(notJson, DESCRIBE, GATED, { store, userId: "u", now: NOW }, ok))).code, "INVALID_INPUT");
});

test("the forwarded Describe it request still carries its body", async () => {
  const store = new MemoryStore();
  let seen: unknown;
  await guardPaidAi(describe("a"), DESCRIBE, GATED, { store, userId: "u", now: NOW }, async (request) => {
    seen = await request.json();
    return Response.json({});
  });
  assert.equal((seen as { sessionId: string }).sessionId, "a");
});

test("the summary reports PRO, scan and uses left", async () => {
  const store = new MemoryStore();
  await store.useDescribe("u", "2026-12-01", "k", 5, 11);
  const free = await entitlementSummary(GATED, { store, userId: "u", now: NOW });
  assert.deepEqual(free, {
    gatingEnabled: true,
    pro: { active: false, source: null, productId: null, expiresAt: null },
    scan: { allowed: false },
    describe: { freePerMonth: 2, usedThisMonth: 1, remaining: 1, resetsAt: "2027-01-01T00:00:00.000Z" },
  });

  store.pro = { active: true, source: "MANUAL", productId: null, expiresAt: null };
  const pro = await entitlementSummary(GATED, { store, userId: "u", now: NOW });
  assert.deepEqual(pro.scan, { allowed: true });
  assert.equal((pro.describe as { remaining: unknown }).remaining, null);

  store.pro = { active: false, source: null, productId: null, expiresAt: null };
  const off = await entitlementSummary({}, { store, userId: "u", now: NOW });
  assert.equal(off.gatingEnabled, false);
  assert.deepEqual(off.scan, { allowed: true }, "with gating off everyone can scan");
  assert.equal((off.describe as { freePerMonth: number }).freePerMonth, 5, "the default allowance is 5");
});

// ---------------------------------------------------------------------------------------------
// Router

const routerDependencies: V2RouterDependencies = {
  verifyAppCheck: async () => ({ tokenPresent: true, valid: true, enforced: false, code: "APP_CHECK_VALID" }),
  verifyFirebaseIdentity: async () => ({
    principal: "firebase-user",
    issuedAt: Math.floor(Date.now() / 1000),
    authenticatedAt: Math.floor(Date.now() / 1000),
    provider: "GOOGLE",
    claimChecks: {
      algorithmAllowed: true, keyResolved: true, issuerValid: true, audienceValid: true, subjectPresent: true,
      issuedAtValid: true, expiryValid: true, emailPresent: false, emailVerified: false,
    },
  }),
};

test("with gating on, the AI routes go through the PRO check, which forwards to the legacy path", async () => {
  const seen: string[] = [];
  const response = await handleV2Request(receipt(), { PRO_GATING_ENABLED: "true" }, async (request) => {
    seen.push(new URL(request.url).pathname);
    return Response.json({ ok: true });
  }, {
    ...routerDependencies,
    handleGuardedAiRequest: async (request, legacyPath, _env, _identity, _requestId, forward) => {
      seen.push(`guard:${legacyPath}`);
      return forward(request);
    },
  });
  assert.equal(response?.status, 200);
  assert.deepEqual(seen, [`guard:${RECEIPT}`, RECEIPT]);
});

test("with gating off, the AI routes skip the PRO check", async () => {
  let guarded = false;
  const response = await handleV2Request(receipt(), {}, ok, {
    ...routerDependencies,
    handleGuardedAiRequest: async () => {
      guarded = true;
      return Response.json({});
    },
  });
  assert.equal(response?.status, 200);
  assert.equal(guarded, false);
});

test("GET /v2/entitlements is authenticated and routed", async () => {
  let called = false;
  const response = await handleV2Request(new Request("https://example.test/v2/entitlements"), {}, ok, {
    ...routerDependencies,
    handleEntitlementsRequest: async () => {
      called = true;
      return Response.json({ gatingEnabled: false });
    },
  });
  assert.equal(response?.status, 200);
  assert.equal(called, true);
});
