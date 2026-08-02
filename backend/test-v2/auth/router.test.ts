import assert from "node:assert/strict";
import test from "node:test";
import { handleV2Request, type V2RouterDependencies } from "../../src/v2/router";
import type { WorkerEnv } from "../../src/v2/types";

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

test("protected route returns a stable auth code and request id", async () => {
  const response = await handleV2Request(
    new Request("https://example.test/v2/ai/jobs", {
      method: "POST",
      headers: { "X-Request-Id": "android-auth-required" },
      body: "{}",
    }),
    { FIREBASE_PROJECT_ID: "evenup-dev" },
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
