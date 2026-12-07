import assert from "node:assert/strict";
import test from "node:test";
import { handleV2Request, type V2RouterDependencies } from "../../src/v2/router";
import type { WorkerEnv } from "../../src/v2/types";
import { publicInviteLanding } from "../../src/friends/routes";

const dependencies: V2RouterDependencies = {
  verifyAppCheck: async () => ({
    tokenPresent: true,
    valid: true,
    enforced: false,
    code: "APP_CHECK_VALID",
  }),
  verifyFirebaseIdentity: async () => ({
    principal: "firebase-user",
    issuedAt: Math.floor(Date.now() / 1000),
    authenticatedAt: Math.floor(Date.now() / 1000),
    provider: "GOOGLE",
    claimChecks: {
      algorithmAllowed: true,
      keyResolved: true,
      issuerValid: true,
      audienceValid: true,
      subjectPresent: true,
      issuedAtValid: true,
      expiryValid: true,
      emailPresent: false,
      emailVerified: false,
    },
  }),
};

for (const [v2Path, legacyPath] of [
  ["/v2/ai/jobs", "/v1/expenses/interpret"],
  ["/v2/receipts/parse", "/v1/receipts/parse"],
] as const) {
  test(`${v2Path} reaches the legacy handler without Hyperdrive or R2`, async () => {
    let observedPath = "";
    const response = await handleV2Request(
      new Request(`https://example.test${v2Path}`, {
        method: "POST",
        headers: { "X-Request-Id": "android-test-request" },
        body: "{}",
      }),
      {} satisfies WorkerEnv,
      async (request) => {
        observedPath = new URL(request.url).pathname;
        return Response.json({ ok: true });
      },
      dependencies,
    );
    assert.equal(response?.status, 200);
    assert.equal(response?.headers.get("X-Request-Id"), "android-test-request");
    assert.equal(observedPath, legacyPath);
  });
}

test("account routes delegate only after authentication while preserving request id", async () => {
  const response = await handleV2Request(
    new Request("https://example.test/v2/account", {
      method: "GET",
      headers: { "X-Request-Id": "account-request" },
    }),
    {},
    async () => Response.json({ unexpected: true }),
    {
      ...dependencies,
      handleAccountRequest: async (_request, _env, identity, requestId) => Response.json({
        state: "ACTIVATION_REQUIRED",
        principalResolved: Boolean(identity.principal),
        requestId,
      }),
    },
  );
  assert.equal(response?.status, 200);
  assert.equal(response?.headers.get("X-Request-Id"), "account-request");
  const body = await response?.json() as { state: string; principalResolved: boolean };
  assert.equal(body.state, "ACTIVATION_REQUIRED");
  assert.equal(body.principalResolved, true);
});

for (const route of [
  { path: "/v2/friends", kind: "social" },
  { path: "/v2/expenses", kind: "expense", method: "POST" },
  { path: "/v2/activity", kind: "activity" },
] as const) {
  test(`${route.path} delegates to its authenticated module`, async () => {
    let observed = "";
    const response = await handleV2Request(
      new Request(`https://example.test${route.path}`, { method: "method" in route ? route.method : "GET" }),
      {},
      async () => Response.json({ unexpected: true }),
      {
        ...dependencies,
        handleFriendsRequest: async () => {
          observed = "social";
          return Response.json({ items: [], nextCursor: null });
        },
        handleExpenseRequest: async () => {
          observed = "expense";
          return Response.json({ expenseId: "expense" }, { status: 201 });
        },
        handleActivityRequest: async () => {
          observed = "activity";
          return Response.json({ events: [], nextCursor: null, unreadCount: 0, markSeenCursor: null });
        },
      },
    );
    assert.equal(observed, route.kind);
    assert.equal(response?.status, route.kind === "expense" ? 201 : 200);
  });
}

test("public invite landing is generic and never embeds the token", async () => {
  const token = "A".repeat(43);
  const response = publicInviteLanding(new Request(`https://setry.app/i/${token}`));
  assert.equal(response?.status, 200);
  assert.equal(response?.headers.get("Cache-Control"), "no-store");
  const html = await response?.text();
  assert.equal(html?.includes(token), false);
  assert.equal(html?.includes("inviter"), false);
});

test("authenticated invite routing never logs the raw token", async () => {
  const token = "B".repeat(43);
  const logs: string[] = [];
  const originalLog = console.log;
  console.log = (...values: unknown[]) => logs.push(values.map(String).join(" "));
  try {
    const response = await handleV2Request(
      new Request(`https://example.test/v2/friend-invites/${token}`),
      {},
      async () => Response.json({ unexpected: true }),
      {
        ...dependencies,
        handleFriendsRequest: async () => Response.json({ inviteId: "safe" }),
      },
    );
    assert.equal(response?.status, 200);
  } finally {
    console.log = originalLog;
  }
  assert.equal(logs.join("\n").includes(token), false);
  assert.match(logs.join("\n"), /\/v2\/friend-invites\/:token/u);
});

test("protected route returns a stable auth code and request id", async () => {
  const response = await handleV2Request(
    new Request("https://example.test/v2/ai/jobs", {
      method: "POST",
      headers: { "X-Request-Id": "android-auth-required" },
      body: "{}",
    }),
    { FIREBASE_PROJECT_ID: "setry-dev" },
    async () => Response.json({ unexpected: true }),
  );
  assert.equal(response?.status, 401);
  assert.equal(response?.headers.get("X-Request-Id"), "android-auth-required");
  assert.deepEqual(await response?.json(), {
    error: {
      code: "AUTH_REQUIRED",
      message: "Sign in with Google to continue.",
    },
    requestId: "android-auth-required",
  });
});
