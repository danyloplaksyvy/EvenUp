import assert from "node:assert/strict";
import test from "node:test";
import { androidAssetLinks } from "../../src/worker";
import type { WorkerEnv } from "../../src/v2/types";

const fingerprint = "3A:C4:B9:04:82:DA:CA:AF:87:59:4F:C0:D7:43:8B:07:BB:8C:81:DB:E1:D1:9B:A0:35:87:4C:B5:E3:41:F8:C1";

test("asset links publishes only the configured Android app association", async () => {
  const response = androidAssetLinks(
    new Request("https://setry-worker.example/.well-known/assetlinks.json"),
    {
      ANDROID_APP_LINKS_PACKAGE_NAME: "com.dps.setry.dev",
      ANDROID_APP_LINKS_SHA256_CERT_FINGERPRINTS: fingerprint,
    } satisfies WorkerEnv,
  );

  assert.equal(response?.status, 200);
  assert.equal(response?.headers.get("Content-Type"), "application/json; charset=utf-8");
  const body = await response?.json() as Array<{
    relation: string[];
    target: { package_name: string; sha256_cert_fingerprints: string[] };
  }>;
  assert.deepEqual(body, [{
    relation: ["delegate_permission/common.handle_all_urls"],
    target: {
      namespace: "android_app",
      package_name: "com.dps.setry.dev",
      sha256_cert_fingerprints: [fingerprint],
    },
  }]);
});

test("asset links fails closed when its public association is incomplete", () => {
  const response = androidAssetLinks(
    new Request("https://setry-worker.example/.well-known/assetlinks.json"),
    {} satisfies WorkerEnv,
  );
  assert.equal(response?.status, 503);
});

test("asset links rejects mutations", () => {
  const response = androidAssetLinks(
    new Request("https://setry-worker.example/.well-known/assetlinks.json", { method: "POST" }),
    {} satisfies WorkerEnv,
  );
  assert.equal(response?.status, 405);
});
