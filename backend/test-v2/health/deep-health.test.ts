import assert from "node:assert/strict";
import test from "node:test";
import { deepHealth } from "../../src/worker";

test("deep health reports unconfigured databases as healthy and a failing D1 as degraded", async () => {
  const unconfigured = await deepHealth({});
  assert.equal(unconfigured.status, 200);
  assert.deepEqual((await unconfigured.json() as any).checks, { postgres: "not_configured", d1: "not_configured" });

  const failingD1 = { prepare: () => ({ first: async () => { throw new Error("down"); } }) };
  const degraded = await deepHealth({ EXPENSES_DB: failingD1 });
  assert.equal(degraded.status, 503);
  assert.equal((await degraded.json() as any).checks.d1, "unavailable");

  const workingD1 = { prepare: () => ({ first: async () => ({ ok: 1 }) }) };
  assert.equal((await deepHealth({ EXPENSES_DB: workingD1 })).status, 200);
});
