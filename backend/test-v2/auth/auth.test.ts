import assert from "node:assert/strict";
import test from "node:test";
import {
  AuthenticationError,
  requireRecentAuthentication,
  verifyAppCheck,
  verifyFirebaseIdentity,
} from "../../src/v2/auth";

const env = { FIREBASE_PROJECT_ID: "setry-dev" };
const now = () => Math.floor(Date.now() / 1000);

test("authentication rejects a missing bearer token", async () => {
  await assert.rejects(
    verifyFirebaseIdentity(new Request("https://example.test/v2/ai/jobs"), env),
    (error: unknown) => error instanceof AuthenticationError && error.code === "AUTH_REQUIRED",
  );
});

test("valid Firebase JWT without email claims succeeds", async () => {
  const fakeVerify = async () => ({
    payload: {
      sub: "firebase-user",
      iat: now(),
      exp: now() + 3600,
      aud: "setry-dev",
      iss: "https://securetoken.google.com/setry-dev",
      firebase: { sign_in_provider: "google.com" },
      auth_time: now() - 10,
      name: "Google User",
      picture: "https://lh3.googleusercontent.com/photo",
    },
    protectedHeader: { alg: "RS256", kid: "test-key" },
  });
  const identity = await verifyFirebaseIdentity(
    new Request("https://example.test/v2/ai/jobs", {
      headers: { Authorization: "Bearer valid" },
    }),
    env,
    fakeVerify as never,
  );
  assert.equal(identity.principal, "firebase-user");
  assert.equal(identity.provider, "GOOGLE");
  assert.equal(identity.authenticatedAt, now() - 10);
  assert.equal(identity.displayName, "Google User");
  assert.equal(identity.photoUrl, "https://lh3.googleusercontent.com/photo");
  assert.equal(identity.claimChecks.emailPresent, false);
  assert.equal(identity.claimChecks.emailVerified, false);
  assert.equal(identity.claimChecks.subjectPresent, true);
});

test("recent authentication accepts a fresh auth_time and rejects a stale one", () => {
  const identity = {
    principal: "firebase-user",
    issuedAt: now(),
    authenticatedAt: now() - 30,
    provider: "GOOGLE" as const,
    claimChecks: {
      algorithmAllowed: true, keyResolved: true, issuerValid: true, audienceValid: true,
      subjectPresent: true, issuedAtValid: true, expiryValid: true,
      emailPresent: false, emailVerified: false,
    },
  };
  requireRecentAuthentication(identity);
  assert.throws(
    () => requireRecentAuthentication({ ...identity, authenticatedAt: now() - 301 }),
    (error: unknown) => error instanceof AuthenticationError &&
      error.code === "RECENT_AUTHENTICATION_REQUIRED",
  );
});

test("authentication rejects a valid non-Google Firebase session", async () => {
  const fakeVerify = async () => ({
    payload: {
      sub: "firebase-user",
      iat: now(),
      exp: now() + 3600,
      aud: "setry-dev",
      iss: "https://securetoken.google.com/setry-dev",
      firebase: { sign_in_provider: "password" },
    },
    protectedHeader: { alg: "RS256", kid: "test-key" },
  });
  await assert.rejects(
    verifyFirebaseIdentity(
      new Request("https://example.test/v2/ai/jobs", {
        headers: { Authorization: "Bearer valid" },
      }),
      env,
      fakeVerify as never,
    ),
    (error: unknown) =>
      error instanceof AuthenticationError &&
      error.status === 403 &&
      error.code === "GOOGLE_PROVIDER_REQUIRED" &&
      error.provider === "OTHER",
  );
});

test("authentication rejects an empty subject after signature verification", async () => {
  const fakeVerify = async () => ({
    payload: {
      sub: "",
      iat: now(),
      exp: now() + 3600,
      aud: "setry-dev",
      iss: "https://securetoken.google.com/setry-dev",
    },
    protectedHeader: { alg: "RS256", kid: "test-key" },
  });
  await assert.rejects(
    verifyFirebaseIdentity(
      new Request("https://example.test/v2/ai/jobs", {
        headers: { Authorization: "Bearer valid" },
      }),
      env,
      fakeVerify as never,
    ),
    (error: unknown) => error instanceof AuthenticationError && error.code === "INVALID_SUBJECT",
  );
});

for (const tokenCase of [
  "malformed",
  "expired",
  "wrong-algorithm",
  "wrong-issuer",
  "wrong-audience",
  "unknown-key",
]) {
  test(`authentication safely rejects ${tokenCase} tokens`, async () => {
    const rejectVerify = async () => { throw new Error(tokenCase); };
    await assert.rejects(
      verifyFirebaseIdentity(
        new Request("https://example.test/v2/ai/jobs", {
          headers: { Authorization: `Bearer ${tokenCase}` },
        }),
        env,
        rejectVerify as never,
      ),
      (error: unknown) => error instanceof AuthenticationError && error.code === "INVALID_TOKEN",
    );
  });
}

test("App Check observation mode reports a missing assertion without rejecting", async () => {
  const result = await verifyAppCheck(
    new Request("https://example.test/v2/ai/jobs"),
    { APP_CHECK_ENFORCED: "false" },
  );
  assert.deepEqual(result, {
    tokenPresent: false,
    valid: false,
    enforced: false,
    code: "APP_CHECK_MISSING",
  });
});

test("App Check observation mode reports an invalid assertion without rejecting", async () => {
  const rejectVerify = async () => { throw new Error("invalid"); };
  const result = await verifyAppCheck(
    new Request("https://example.test/v2/ai/jobs", {
      headers: { "X-Firebase-AppCheck": "invalid" },
    }),
    {
      APP_CHECK_ENFORCED: "false",
      APP_CHECK_AUDIENCE: "projects/123",
      APP_CHECK_ISSUER: "https://firebaseappcheck.googleapis.com/123",
    },
    rejectVerify as never,
  );
  assert.equal(result.code, "APP_CHECK_INVALID");
  assert.equal(result.valid, false);
});

test("App Check enforcement rejects a missing assertion", async () => {
  await assert.rejects(
    verifyAppCheck(
      new Request("https://example.test/v2/ai/jobs"),
      { APP_CHECK_ENFORCED: "true" },
    ),
    (error: unknown) =>
      error instanceof AuthenticationError &&
      error.status === 403 &&
      error.code === "APP_CHECK_REQUIRED",
  );
});

test("App Check enforcement rejects an invalid assertion with a stable error code", async () => {
  const rejectVerify = async () => { throw new Error("invalid"); };
  await assert.rejects(
    verifyAppCheck(
      new Request("https://example.test/v2/ai/jobs", {
        headers: { "X-Firebase-AppCheck": "invalid" },
      }),
      {
        APP_CHECK_ENFORCED: "true",
        APP_CHECK_AUDIENCE: "projects/123",
        APP_CHECK_ISSUER: "https://firebaseappcheck.googleapis.com/123",
      },
      rejectVerify as never,
    ),
    (error: unknown) =>
      error instanceof AuthenticationError &&
      error.status === 403 &&
      error.code === "INVALID_APP_CHECK_TOKEN",
  );
});
