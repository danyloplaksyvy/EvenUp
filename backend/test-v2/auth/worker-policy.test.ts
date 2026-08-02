import assert from "node:assert/strict";
import test from "node:test";
import worker from "../../src/worker";

test("legacy anonymous AI and receipt writes can be closed independently", async () => {
  for (const path of ["/v1/expenses/interpret", "/v1/receipts/parse"]) {
    const response = await worker.fetch(
      new Request(`https://example.test${path}`, {
        method: "POST",
        headers: {
          "Content-Type": "application/json",
          "X-Request-Id": "android-legacy-block",
        },
        body: "{}",
      }),
      { ALLOW_ANONYMOUS_AI_RECEIPT: "false" },
    );
    assert.equal(response.status, 401);
    const body = await response.json() as { error: { code: string }; requestId: string };
    assert.equal(body.error.code, "AUTHENTICATED_V2_REQUIRED");
    assert.equal(body.requestId, "android-legacy-block");
  }
});

test("manual expense save remains on the anonymous D1 route", async () => {
  const response = await worker.fetch(
    new Request("https://example.test/v1/expenses", {
      method: "POST",
      headers: { "Content-Type": "application/json" },
      body: "{}",
    }),
    { ALLOW_ANONYMOUS_AI_RECEIPT: "false" },
  );

  assert.notEqual(response.status, 401);
  const body = await response.json() as { error?: { code?: string } };
  assert.notEqual(body.error?.code, "AUTHENTICATED_V2_REQUIRED");
});
