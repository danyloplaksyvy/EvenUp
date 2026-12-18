import assert from "node:assert/strict";
import test from "node:test";
import { decodeJwt, exportPKCS8, generateKeyPair } from "jose";
import {
  firebaseCustomToken,
  firebaseUidForEmail,
  handleEmailCodeRequest,
  normalizedEmail,
  randomCode,
  sendWithResend,
  type EmailCodeDependencies,
  type EmailCodeStore,
  type StoredCode,
} from "../../src/v2/email-code";
import { handleV2Request, type V2RouterDependencies } from "../../src/v2/router";
import { AuthenticationError, verifyFirebaseIdentity } from "../../src/v2/auth";
import type { WorkerEnv } from "../../src/v2/types";

const env: WorkerEnv = { EMAIL_SIGN_IN_ENABLED: "true", EMAIL_CODE_KEY: "test-key" };

class MemoryStore implements EmailCodeStore {
  codes = new Map<string, StoredCode>();
  counts = new Map<string, number>();

  async count(principal: string, operation: string): Promise<number> {
    const key = `${principal}|${operation}`;
    const next = (this.counts.get(key) ?? 0) + 1;
    this.counts.set(key, next);
    return next;
  }
  async save(emailKey: string, codeHash: string, expiresAt: Date): Promise<void> {
    this.codes.set(emailKey, { codeHash, expiresAt, failedAttempts: 0 });
  }
  async read(emailKey: string): Promise<StoredCode | null> {
    return this.codes.get(emailKey) ?? null;
  }
  async recordFailure(emailKey: string): Promise<number | null> {
    const stored = this.codes.get(emailKey);
    if (!stored) return null;
    stored.failedAttempts += 1;
    return stored.failedAttempts;
  }
  async consume(emailKey: string, codeHash: string): Promise<boolean> {
    const stored = this.codes.get(emailKey);
    if (!stored || stored.codeHash !== codeHash) return false;
    this.codes.delete(emailKey);
    return true;
  }
  async remove(emailKey: string): Promise<void> {
    this.codes.delete(emailKey);
  }
}

function harness(code = "123456") {
  const store = new MemoryStore();
  const sent: Array<{ email: string; code: string }> = [];
  let clock = new Date("2026-12-17T10:00:00Z");
  const deps: EmailCodeDependencies = {
    store,
    sendCode: async (email, sentCode) => {
      sent.push({ email, code: sentCode });
    },
    firebaseUidForEmail: async (email) => `uid-for-${email}`,
    customToken: async (uid) => `custom-token-for-${uid}`,
    newCode: () => code,
    now: () => clock,
  };
  return {
    store,
    sent,
    deps,
    advance(seconds: number) {
      clock = new Date(clock.getTime() + seconds * 1000);
    },
  };
}

function post(path: string, body: unknown, address = "203.0.113.7"): Request {
  return new Request(`https://example.test${path}`, {
    method: "POST",
    headers: { "Content-Type": "application/json", "CF-Connecting-IP": address },
    body: JSON.stringify(body),
  });
}

const start = (deps: EmailCodeDependencies, email: string, address?: string) =>
  handleEmailCodeRequest(post("/v2/auth/email-code", { email }, address), env, "request-1", deps);
const verify = (deps: EmailCodeDependencies, email: string, code: string, address?: string) =>
  handleEmailCodeRequest(post("/v2/auth/email-code/verify", { email, code }, address), env, "request-2", deps);

test("a sent code signs in once and returns a custom token for the address", async () => {
  const { deps, sent } = harness();
  const started = await start(deps, "  Olha@Example.COM ");
  assert.equal(started.status, 202);
  assert.deepEqual(await started.json(), { expiresInSeconds: 600, resendAfterSeconds: 60 });
  assert.deepEqual(sent, [{ email: "olha@example.com", code: "123456" }]);

  const verified = await verify(deps, "olha@example.com", "123456");
  assert.equal(verified.status, 200);
  assert.deepEqual(await verified.json(), { customToken: "custom-token-for-uid-for-olha@example.com" });

  const reused = await verify(deps, "olha@example.com", "123456");
  assert.equal(reused.status, 400);
  assert.equal((await reused.json()).error.code, "EMAIL_CODE_EXPIRED");
});

test("neither the address nor the code is stored in clear", async () => {
  const { deps, store } = harness("482913");
  await start(deps, "olha@example.com");
  const [[emailKey, stored]] = [...store.codes.entries()];
  assert.doesNotMatch(emailKey, /olha|example/);
  assert.doesNotMatch(stored.codeHash, /482913/);
  assert.match(emailKey, /^[0-9a-f]{64}$/);
});

test("a wrong code says how many tries are left and the fifth wrong try ends the code", async () => {
  const { deps } = harness();
  await start(deps, "olha@example.com");
  for (const attemptsLeft of [4, 3, 2, 1]) {
    const response = await verify(deps, "olha@example.com", "000000");
    assert.equal(response.status, 400);
    const body = await response.json();
    assert.equal(body.error.code, "EMAIL_CODE_INVALID");
    assert.deepEqual(body.error.details, { attemptsLeft });
  }
  const fifth = await verify(deps, "olha@example.com", "000000");
  assert.equal((await fifth.json()).error.code, "EMAIL_CODE_EXPIRED");
  const right = await verify(deps, "olha@example.com", "123456");
  assert.equal((await right.json()).error.code, "EMAIL_CODE_EXPIRED", "the right code no longer works");
});

test("a code expires after ten minutes", async () => {
  const { deps, advance } = harness();
  await start(deps, "olha@example.com");
  advance(600);
  const response = await verify(deps, "olha@example.com", "123456");
  assert.equal((await response.json()).error.code, "EMAIL_CODE_EXPIRED");
});

test("a new code replaces the old one and resets the tries", async () => {
  const first = harness("111111");
  await start(first.deps, "olha@example.com");
  await verify(first.deps, "olha@example.com", "000000");
  first.deps.newCode = () => "222222";
  first.store.counts.clear();
  await start(first.deps, "olha@example.com");
  const old = await verify(first.deps, "olha@example.com", "111111");
  assert.deepEqual((await old.json()).error.details, { attemptsLeft: 4 });
  const fresh = await verify(first.deps, "olha@example.com", "222222");
  assert.equal(fresh.status, 200);
});

test("one address gets one code a minute", async () => {
  const { deps, sent } = harness();
  assert.equal((await start(deps, "olha@example.com")).status, 202);
  const again = await start(deps, "olha@example.com");
  assert.equal(again.status, 429);
  assert.equal((await again.json()).error.code, "RATE_LIMITED");
  assert.equal(sent.length, 1);
});

test("one network sends at most ten codes a minute", async () => {
  const { deps } = harness();
  for (let index = 0; index < 10; index += 1) {
    assert.equal((await start(deps, `person${index}@example.com`)).status, 202);
  }
  assert.equal((await start(deps, "person10@example.com")).status, 429);
  assert.equal((await start(deps, "person10@example.com", "198.51.100.1")).status, 202);
});

test("a failed send removes the code and reports the service as unavailable", async () => {
  const { deps, store } = harness();
  deps.sendCode = async () => {
    throw new Error("network");
  };
  const response = await start(deps, "olha@example.com");
  assert.equal(response.status, 502);
  assert.equal((await response.json()).error.code, "EMAIL_SIGN_IN_UNAVAILABLE");
  assert.equal(store.codes.size, 0);
});

test("bad input, a disabled flag and a missing key are refused", async () => {
  const { deps } = harness();
  assert.equal((await (await start(deps, "not-an-email")).json()).error.code, "INVALID_EMAIL");
  const shortCode = await verify(deps, "olha@example.com", "12345");
  assert.equal((await shortCode.json()).error.code, "INVALID_INPUT");
  const disabled = await handleEmailCodeRequest(
    post("/v2/auth/email-code", { email: "olha@example.com" }),
    { EMAIL_CODE_KEY: "k" },
    "r",
    deps,
  );
  assert.equal((await disabled.json()).error.code, "EMAIL_SIGN_IN_DISABLED");
  const unconfigured = await handleEmailCodeRequest(
    post("/v2/auth/email-code", { email: "olha@example.com" }),
    { EMAIL_SIGN_IN_ENABLED: "true" },
    "r",
  );
  assert.equal((await unconfigured.json()).error.code, "EMAIL_SIGN_IN_NOT_CONFIGURED");
});

test("addresses are trimmed and lowercased", () => {
  assert.equal(normalizedEmail(" Dana@Example.Test "), "dana@example.test");
  assert.throws(() => normalizedEmail(`${"a".repeat(250)}@x.io`));
});

test("codes are six digits", () => {
  for (let index = 0; index < 200; index += 1) assert.match(randomCode(), /^\d{6}$/);
});

test("Resend receives the code, the sender and the address", async () => {
  let observed: { url: string; init: RequestInit } | undefined;
  await sendWithResend(
    { RESEND_API_KEY: "re_test", EMAIL_CODE_FROM: "Split Pay <hello@example.test>" },
    (async (url: string, init: RequestInit) => {
      observed = { url, init };
      return new Response("{}", { status: 200 });
    }) as typeof fetch,
    "olha@example.com",
    "123456",
  );
  assert.equal(observed?.url, "https://api.resend.com/emails");
  assert.equal((observed?.init.headers as Record<string, string>).Authorization, "Bearer re_test");
  const body = JSON.parse(String(observed?.init.body));
  assert.deepEqual(body.to, ["olha@example.com"]);
  assert.equal(body.from, "Split Pay <hello@example.test>");
  assert.match(body.subject, /123456/);
  assert.match(body.text, /123456/);
});

async function serviceAccountEnv(): Promise<WorkerEnv> {
  const { privateKey } = await generateKeyPair("RS256", { extractable: true });
  return {
    FIREBASE_PROJECT_ID: "setry-dev",
    FIREBASE_SERVICE_ACCOUNT_EMAIL: "worker@setry-dev.iam.gserviceaccount.com",
    FIREBASE_SERVICE_ACCOUNT_PRIVATE_KEY: await exportPKCS8(privateKey),
  };
}

function identityToolkit(users: Array<Record<string, unknown>>) {
  const calls: Array<{ path: string; body: Record<string, unknown> }> = [];
  const fetcher = (async (url: string, init: RequestInit) => {
    if (url === "https://oauth2.googleapis.com/token") {
      return Response.json({ access_token: "access", expires_in: 3600 });
    }
    const path = url.replace("https://identitytoolkit.googleapis.com/v1/projects/setry-dev/", "");
    const body = JSON.parse(String(init.body));
    calls.push({ path, body });
    if (path === "accounts:lookup") return Response.json(users.length ? { users } : {});
    if (path === "accounts") return Response.json({ localId: "new-uid" });
    return Response.json({});
  }) as typeof fetch;
  return { calls, fetcher };
}

test("an address that signed up with Google gets the same Firebase user", async () => {
  const { calls, fetcher } = identityToolkit([{ localId: "google-uid", emailVerified: true }]);
  assert.equal(await firebaseUidForEmail(await serviceAccountEnv(), fetcher, "olha@example.com"), "google-uid");
  assert.deepEqual(calls.map((call) => call.path), ["accounts:lookup"]);
});

test("a new address gets a new Firebase user with the email verified", async () => {
  const { calls, fetcher } = identityToolkit([]);
  assert.equal(await firebaseUidForEmail(await serviceAccountEnv(), fetcher, "new@example.com"), "new-uid");
  assert.deepEqual(calls[1], { path: "accounts", body: { email: "new@example.com", emailVerified: true } });
});

test("an unverified existing address is marked verified, a disabled one is refused", async () => {
  const unverified = identityToolkit([{ localId: "old-uid", emailVerified: false }]);
  assert.equal(await firebaseUidForEmail(await serviceAccountEnv(), unverified.fetcher, "a@example.com"), "old-uid");
  assert.deepEqual(unverified.calls[1], { path: "accounts:update", body: { localId: "old-uid", emailVerified: true } });

  const disabled = identityToolkit([{ localId: "off-uid", disabled: true }]);
  await assert.rejects(firebaseUidForEmail(await serviceAccountEnv(), disabled.fetcher, "b@example.com"));
});

test("the custom token is a Firebase custom token for the uid", async () => {
  const token = await firebaseCustomToken(await serviceAccountEnv(), "google-uid");
  const claims = decodeJwt(token);
  assert.equal(claims.uid, "google-uid");
  assert.equal(claims.iss, "worker@setry-dev.iam.gserviceaccount.com");
  assert.equal(claims.aud, "https://identitytoolkit.googleapis.com/google.identity.identitytoolkit.v1.IdentityToolkit");
  assert.ok((claims.exp as number) - (claims.iat as number) <= 3600);
});

test("the router sends email-code routes on without a Firebase session but with App Check", async () => {
  let identityChecked = false;
  let handled = false;
  const dependencies: V2RouterDependencies = {
    verifyAppCheck: async () => ({ tokenPresent: true, valid: true, enforced: true, code: "APP_CHECK_VALID" }),
    verifyFirebaseIdentity: async () => {
      identityChecked = true;
      throw new AuthenticationError("AUTH_REQUIRED");
    },
    handleEmailCodeRequest: async () => {
      handled = true;
      return Response.json({ expiresInSeconds: 600 }, { status: 202 });
    },
  };
  const response = await handleV2Request(post("/v2/auth/email-code", { email: "a@example.com" }), {}, async () =>
    new Response(null, { status: 500 }), dependencies);
  assert.equal(response?.status, 202);
  assert.ok(response?.headers.get("X-Request-Id"));
  assert.equal(handled, true);
  assert.equal(identityChecked, false);

  const refused = await handleV2Request(post("/v2/auth/email-code", { email: "a@example.com" }), {}, async () =>
    new Response(null, { status: 500 }), {
    ...dependencies,
    verifyAppCheck: async () => {
      throw new AuthenticationError("APP_CHECK_REQUIRED", 403);
    },
  });
  assert.equal(refused?.status, 403);
});

const now = () => Math.floor(Date.now() / 1000);

function customSession(emailVerified: boolean) {
  return async () => ({
    payload: {
      sub: "google-uid",
      iat: now(),
      exp: now() + 3600,
      aud: "setry-dev",
      iss: "https://securetoken.google.com/setry-dev",
      email: "olha@example.com",
      email_verified: emailVerified,
      firebase: { sign_in_provider: "custom" },
    },
    protectedHeader: { alg: "RS256", kid: "test-key" },
  });
}

test("a session from an email code is accepted as an email sign-in", async () => {
  const identity = await verifyFirebaseIdentity(
    new Request("https://example.test/v2/account", { headers: { Authorization: "Bearer valid" } }),
    { FIREBASE_PROJECT_ID: "setry-dev" },
    customSession(true) as never,
  );
  assert.equal(identity.provider, "EMAIL");
  assert.equal(identity.principal, "google-uid");
  assert.equal(identity.verifiedEmail, "olha@example.com");
});

test("a custom session without a verified email is still refused", async () => {
  await assert.rejects(
    verifyFirebaseIdentity(
      new Request("https://example.test/v2/account", { headers: { Authorization: "Bearer valid" } }),
      { FIREBASE_PROJECT_ID: "setry-dev" },
      customSession(false) as never,
    ),
    (error: unknown) => error instanceof AuthenticationError && error.code === "GOOGLE_PROVIDER_REQUIRED",
  );
});
