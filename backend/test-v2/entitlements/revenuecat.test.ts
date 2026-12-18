import assert from "node:assert/strict";
import test from "node:test";
import {
  parseRevenueCatEvent,
  proChangeFor,
  revenueCatWebhook,
  REVENUECAT_WEBHOOK_PATH,
  type ProChange,
  type RevenueCatStore,
} from "../../src/v2/revenuecat";
import { handleV2Request } from "../../src/v2/router";
import type { WorkerEnv } from "../../src/v2/types";

const USER = "4f1c2d8e-1111-4a2b-9c3d-0123456789ab";
const OTHER = "9a8b7c6d-2222-4e5f-8a9b-ba9876543210";
const SECRET = "test-webhook-secret";
const config = { entitlementId: "pro", tripPassProductId: "pro_trip_pass", allowSandbox: false };
const env = { REVENUECAT_WEBHOOK_SECRET: SECRET } as WorkerEnv;
const NOW = new Date("2026-12-18T12:00:00Z");

function event(fields: Record<string, unknown>) {
  return parseRevenueCatEvent({
    api_version: "1.0",
    event: {
      id: "evt-1",
      type: "INITIAL_PURCHASE",
      app_user_id: USER,
      product_id: "pro_yearly",
      entitlement_ids: ["pro"],
      environment: "PRODUCTION",
      event_timestamp_ms: NOW.getTime(),
      purchased_at_ms: NOW.getTime(),
      expiration_at_ms: Date.UTC(2027, 11, 18),
      ...fields,
    },
  });
}

class MemoryStore implements RevenueCatStore {
  claimed = new Set<string>();
  applied: ProChange[] = [];
  failNext = false;
  async claimEvent(id: string) {
    if (this.claimed.has(id)) return false;
    this.claimed.add(id);
    return true;
  }
  async releaseEvent(id: string) {
    this.claimed.delete(id);
  }
  async apply(change: ProChange) {
    if (this.failNext) {
      this.failNext = false;
      throw new Error("database down");
    }
    this.applied.push(change);
  }
}

function webhook(body: unknown, authorization: string | null = `Bearer ${SECRET}`, method = "POST") {
  const headers: Record<string, string> = { "Content-Type": "application/json" };
  if (authorization !== null) headers.Authorization = authorization;
  return new Request(`https://worker.test${REVENUECAT_WEBHOOK_PATH}`, {
    method,
    headers,
    body: method === "POST" ? JSON.stringify(body) : undefined,
  });
}

test("a purchase grants PRO until it expires", () => {
  assert.deepEqual(proChangeFor(event({}), config), {
    kind: "GRANT",
    userId: USER,
    productId: "pro_yearly",
    expiresAt: new Date(Date.UTC(2027, 11, 18)),
    extend: false,
    eventAt: NOW,
  });
  for (const type of ["RENEWAL", "UNCANCELLATION", "PRODUCT_CHANGE", "CANCELLATION", "BILLING_ISSUE", "SUBSCRIPTION_EXTENDED"]) {
    assert.equal(proChangeFor(event({ type }), config).kind, "GRANT", type);
  }
  assert.equal(proChangeFor(event({ type: "EXPIRATION" }), config).kind, "EXPIRE");
});

test("the trip pass lasts 30 days from purchase and a refund ends it", () => {
  const purchased = Date.UTC(2026, 11, 1);
  const pass = proChangeFor(event({
    type: "NON_RENEWING_PURCHASE",
    product_id: "pro_trip_pass",
    purchased_at_ms: purchased,
    expiration_at_ms: null,
  }), config);
  assert.equal(pass.kind, "GRANT");
  if (pass.kind === "GRANT") {
    assert.deepEqual(pass.expiresAt, new Date(purchased + 30 * 24 * 60 * 60 * 1000));
    assert.equal(pass.extend, true);
  }
  assert.equal(proChangeFor(event({ type: "CANCELLATION", product_id: "pro_trip_pass", expiration_at_ms: null }), config).kind, "EXPIRE");
  assert.equal(
    proChangeFor(event({ type: "NON_RENEWING_PURCHASE", product_id: "pro_trip_pass", entitlement_ids: [] }), config).kind,
    "GRANT",
    "the pass counts even when RevenueCat doesn't attach it to the entitlement",
  );
});

test("events that are not about a Split Pay account's PRO change nothing", () => {
  assert.deepEqual(proChangeFor(event({ type: "TEST" }), config), { kind: "NONE", reason: "TEST" });
  assert.deepEqual(proChangeFor(event({ app_user_id: "$RCAnonymousID:abc" }), config), { kind: "NONE", reason: "NO_ACCOUNT" });
  assert.deepEqual(proChangeFor(event({ entitlement_ids: ["gold"] }), config), { kind: "NONE", reason: "OTHER_ENTITLEMENT" });
  assert.deepEqual(proChangeFor(event({ type: "SUBSCRIPTION_PAUSED" }), config), { kind: "NONE", reason: "IGNORED_TYPE" });
  assert.deepEqual(proChangeFor(event({ environment: "SANDBOX" }), config), { kind: "NONE", reason: "SANDBOX" });
  assert.equal(proChangeFor(event({ environment: "SANDBOX" }), { ...config, allowSandbox: true }).kind, "GRANT");
});

test("a transfer moves PRO between Split Pay accounts", () => {
  assert.deepEqual(
    proChangeFor(event({ type: "TRANSFER", transferred_from: [USER, "$RCAnonymousID:x"], transferred_to: [OTHER] }), config),
    { kind: "TRANSFER", from: [USER], to: OTHER, eventAt: NOW },
  );
  assert.equal(proChangeFor(event({ type: "TRANSFER", transferred_from: ["$RCAnonymousID:x"], transferred_to: [OTHER] }), config).kind, "NONE");
});

test("malformed bodies are refused", () => {
  assert.throws(() => parseRevenueCatEvent({}), /INVALID_INPUT/u);
  assert.throws(() => parseRevenueCatEvent({ event: { type: "RENEWAL" } }), /INVALID_INPUT/u);
});

test("the webhook needs the shared secret", async () => {
  const store = new MemoryStore();
  const body = { event: { id: "e", type: "TEST" } };
  await assert.rejects(revenueCatWebhook(webhook(body, null), env, { store, now: NOW }), /UNAUTHORIZED/u);
  await assert.rejects(revenueCatWebhook(webhook(body, `Bearer ${SECRET}x`), env, { store, now: NOW }), /UNAUTHORIZED/u);
  await assert.rejects(revenueCatWebhook(webhook(body, SECRET), env, { store, now: NOW }), /UNAUTHORIZED/u);
  await assert.rejects(revenueCatWebhook(webhook(body), {} as WorkerEnv, { store, now: NOW }), /FEATURE_DISABLED/u);
  await assert.rejects(revenueCatWebhook(webhook(body, `Bearer ${SECRET}`, "GET"), env, { store, now: NOW }), /METHOD_NOT_ALLOWED/u);
  assert.deepEqual(await revenueCatWebhook(webhook(body), env, { store, now: NOW }), { applied: false, reason: "TEST" });
});

test("a retried event is applied once, and a failed one can be retried", async () => {
  const store = new MemoryStore();
  const body = { event: { id: "evt-9", type: "RENEWAL", app_user_id: USER, entitlement_ids: ["pro"], event_timestamp_ms: NOW.getTime() } };
  store.failNext = true;
  await assert.rejects(revenueCatWebhook(webhook(body), env, { store, now: NOW }), /database down/u);
  assert.deepEqual(await revenueCatWebhook(webhook(body), env, { store, now: NOW }), { applied: true });
  assert.deepEqual(await revenueCatWebhook(webhook(body), env, { store, now: NOW }), { applied: false, reason: "DUPLICATE" });
  assert.equal(store.applied.length, 1);
});

test("the router sends the webhook straight to its handler, with no app sign-in", async () => {
  let called = 0;
  const response = await handleV2Request(webhook({}), {} as WorkerEnv, async () => new Response("legacy"), {
    verifyAppCheck: async () => { throw new Error("App Check must not run for RevenueCat"); },
    verifyFirebaseIdentity: async () => { throw new Error("Sign-in must not run for RevenueCat"); },
    handleRevenueCatWebhook: async () => {
      called += 1;
      return new Response("{}", { status: 200 });
    },
  } as any);
  assert.equal(called, 1);
  assert.equal(response?.status, 200);
  assert.ok(response?.headers.get("X-Request-Id"));
});
