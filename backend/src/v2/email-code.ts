import { SignJWT, importPKCS8 } from "jose";
import type { Sql } from "postgres";
import { V2HttpError, configuredLimit, database, json, problem, safeJson, sha256Hex } from "./platform";
import type { WorkerEnv } from "./types";

/**
 * Email + 6-digit code sign-in (Redesign v2 Phase 6.1).
 *
 * `POST /v2/auth/email-code` sends a code by Resend. `POST /v2/auth/email-code/verify` checks it
 * and returns a Firebase custom token for the Firebase user with that email (found, or created
 * with the email marked verified), so a person who signed up with Google reaches the same account.
 * The app signs in to Firebase with the token and every other route keeps using ID tokens.
 *
 * Neither the address nor the code is stored: both are HMACs keyed with EMAIL_CODE_KEY.
 */

export const EMAIL_CODE_START_PATH = "/v2/auth/email-code";
export const EMAIL_CODE_VERIFY_PATH = "/v2/auth/email-code/verify";

export const CODE_LIFETIME_SECONDS = 10 * 60;
export const RESEND_AFTER_SECONDS = 60;
export const MAXIMUM_ATTEMPTS = 5;

const EMAIL_MAXIMUM_LENGTH = 254;
const EMAIL_PATTERN = /^[^\s@]+@[^\s@]+\.[^\s@]+$/u;
const CODE_PATTERN = /^\d{6}$/u;
const EXTERNAL_TIMEOUT_MS = 10_000;
const IDENTITY_TOOLKIT = "https://identitytoolkit.googleapis.com/v1";
const CUSTOM_TOKEN_AUDIENCE =
  "https://identitytoolkit.googleapis.com/google.identity.identitytoolkit.v1.IdentityToolkit";

export function isEmailCodePath(path: string): boolean {
  return path === EMAIL_CODE_START_PATH || path === EMAIL_CODE_VERIFY_PATH;
}

export interface StoredCode {
  codeHash: string;
  expiresAt: Date;
  failedAttempts: number;
}

/** Persistence for codes and send limits; Postgres in the Worker, in memory in tests. */
export interface EmailCodeStore {
  /** Counts one more use of [operation] by [principal] in the current window and returns the count. */
  count(principal: string, operation: string, window: "minute" | "day"): Promise<number>;
  /** Replaces any pending code for the address and resets its failed attempts. */
  save(emailKey: string, codeHash: string, expiresAt: Date): Promise<void>;
  read(emailKey: string): Promise<StoredCode | null>;
  /** Adds one failed attempt and returns the new total, or null when no code is pending. */
  recordFailure(emailKey: string): Promise<number | null>;
  /** Deletes the code when it still matches; true when this call used it. */
  consume(emailKey: string, codeHash: string): Promise<boolean>;
  remove(emailKey: string): Promise<void>;
}

export interface EmailCodeDependencies {
  store: EmailCodeStore;
  sendCode(email: string, code: string): Promise<void>;
  /** The Firebase uid for a verified address: the existing user, or a new one. */
  firebaseUidForEmail(email: string): Promise<string>;
  customToken(uid: string): Promise<string>;
  newCode(): string;
  now(): Date;
}

export async function handleEmailCodeRequest(
  request: Request,
  env: WorkerEnv,
  requestId: string,
  dependencies?: EmailCodeDependencies,
): Promise<Response> {
  let sql: Sql | undefined;
  try {
    if (request.method !== "POST") throw new V2HttpError(405, "METHOD_NOT_ALLOWED");
    if (env.EMAIL_SIGN_IN_ENABLED !== "true") throw new V2HttpError(503, "EMAIL_SIGN_IN_DISABLED");
    const key = env.EMAIL_CODE_KEY;
    let deps = dependencies;
    if (!deps) {
      if (!key || !env.RESEND_API_KEY || !env.EMAIL_CODE_FROM || !env.FIREBASE_PROJECT_ID ||
          !env.FIREBASE_SERVICE_ACCOUNT_EMAIL || !env.FIREBASE_SERVICE_ACCOUNT_PRIVATE_KEY) {
        throw new V2HttpError(503, "EMAIL_SIGN_IN_NOT_CONFIGURED");
      }
      sql = database(env);
      deps = workerDependencies(env, sql);
    }
    if (!key) throw new V2HttpError(503, "EMAIL_SIGN_IN_NOT_CONFIGURED");
    const body = await safeJson(request);
    const address = clientAddress(request);
    const path = new URL(request.url).pathname;
    const result = path === EMAIL_CODE_VERIFY_PATH
      ? await verifyCode(body, address, key, env, deps)
      : await startCode(body, address, key, env, deps);
    return json(result.body, result.status, requestId);
  } catch (error) {
    if (error instanceof V2HttpError) return problem(error, requestId);
    console.error(JSON.stringify({
      event: "email_code_failed",
      requestId,
      code: error instanceof EmailCodeUpstreamError ? error.code : "INTERNAL_ERROR",
    }));
    return problem(new V2HttpError(502, "EMAIL_SIGN_IN_UNAVAILABLE"), requestId);
  } finally {
    await sql?.end({ timeout: 1 }).catch(() => undefined);
  }
}

export async function startCode(
  body: unknown,
  address: string,
  key: string,
  env: WorkerEnv,
  deps: EmailCodeDependencies,
): Promise<{ status: number; body: Record<string, unknown> }> {
  const email = normalizedEmail(field(body, "email"));
  const emailKey = await hmacHex(key, `email:${email}`);
  // The network first, so a refused request does not use up the address's allowance.
  await limit(deps, `email-code:ip:${address}`, "email_code_send", 10, "minute");
  await limit(deps, `email-code:ip:${address}`, "email_code_send", configuredLimit(env.EMAIL_CODES_PER_IP_PER_DAY, 50, 1000), "day");
  await limit(deps, `email-code:email:${emailKey}`, "email_code_send", 1, "minute");
  await limit(deps, `email-code:email:${emailKey}`, "email_code_send", configuredLimit(env.EMAIL_CODES_PER_EMAIL_PER_DAY, 10, 50), "day");

  const code = deps.newCode();
  const expiresAt = new Date(deps.now().getTime() + CODE_LIFETIME_SECONDS * 1000);
  await deps.store.save(emailKey, await codeHash(key, emailKey, code), expiresAt);
  try {
    await deps.sendCode(email, code);
  } catch (error) {
    await deps.store.remove(emailKey);
    throw error;
  }
  return {
    status: 202,
    body: { expiresInSeconds: CODE_LIFETIME_SECONDS, resendAfterSeconds: RESEND_AFTER_SECONDS },
  };
}

export async function verifyCode(
  body: unknown,
  address: string,
  key: string,
  env: WorkerEnv,
  deps: EmailCodeDependencies,
): Promise<{ status: number; body: Record<string, unknown> }> {
  const email = normalizedEmail(field(body, "email"));
  const code = field(body, "code").trim();
  if (!CODE_PATTERN.test(code)) throw new V2HttpError(400, "INVALID_INPUT");
  // Guessing across many addresses from one place is slowed here; one address has 5 tries.
  await limit(deps, `email-code:ip:${address}`, "email_code_verify", 30, "minute");

  const emailKey = await hmacHex(key, `email:${email}`);
  const stored = await deps.store.read(emailKey);
  if (!stored || stored.expiresAt.getTime() <= deps.now().getTime() || stored.failedAttempts >= MAXIMUM_ATTEMPTS) {
    if (stored) await deps.store.remove(emailKey);
    throw new V2HttpError(400, "EMAIL_CODE_EXPIRED");
  }
  const hash = await codeHash(key, emailKey, code);
  if (!constantTimeEqual(hash, stored.codeHash)) {
    const failures = await deps.store.recordFailure(emailKey) ?? MAXIMUM_ATTEMPTS;
    const attemptsLeft = Math.max(0, MAXIMUM_ATTEMPTS - failures);
    if (attemptsLeft === 0) {
      await deps.store.remove(emailKey);
      throw new V2HttpError(400, "EMAIL_CODE_EXPIRED");
    }
    throw new V2HttpError(400, "EMAIL_CODE_INVALID", { attemptsLeft });
  }
  if (!await deps.store.consume(emailKey, hash)) throw new V2HttpError(400, "EMAIL_CODE_EXPIRED");

  const uid = await deps.firebaseUidForEmail(email);
  return { status: 200, body: { customToken: await deps.customToken(uid) } };
}

/** A uniformly random 6-digit code. */
export function randomCode(): string {
  const values = new Uint32Array(1);
  const ceiling = Math.floor(0x1_0000_0000 / 1_000_000) * 1_000_000;
  do {
    crypto.getRandomValues(values);
  } while (values[0] >= ceiling);
  return String(values[0] % 1_000_000).padStart(6, "0");
}

export function normalizedEmail(value: string): string {
  const email = value.trim().toLowerCase();
  if (email.length > EMAIL_MAXIMUM_LENGTH || !EMAIL_PATTERN.test(email)) {
    throw new V2HttpError(400, "INVALID_EMAIL");
  }
  return email;
}

function field(body: unknown, name: string): string {
  const value = body && typeof body === "object" ? (body as Record<string, unknown>)[name] : undefined;
  if (typeof value !== "string") throw new V2HttpError(400, "INVALID_INPUT");
  return value;
}

async function limit(
  deps: EmailCodeDependencies,
  principal: string,
  operation: string,
  maximum: number,
  window: "minute" | "day",
): Promise<void> {
  if (await deps.store.count(principal, `${operation}_${window}`, window) > maximum) {
    throw new V2HttpError(429, "RATE_LIMITED");
  }
}

function clientAddress(request: Request): string {
  const address = request.headers.get("CF-Connecting-IP")?.trim();
  return address && address.length <= 64 ? address : "unknown";
}

async function hmacHex(key: string, value: string): Promise<string> {
  const cryptoKey = await crypto.subtle.importKey(
    "raw",
    new TextEncoder().encode(key),
    { name: "HMAC", hash: "SHA-256" },
    false,
    ["sign"],
  );
  const signature = await crypto.subtle.sign("HMAC", cryptoKey, new TextEncoder().encode(value));
  return [...new Uint8Array(signature)].map((byte) => byte.toString(16).padStart(2, "0")).join("");
}

function codeHash(key: string, emailKey: string, code: string): Promise<string> {
  return hmacHex(key, `code:${emailKey}:${code}`);
}

function constantTimeEqual(left: string, right: string): boolean {
  if (left.length !== right.length) return false;
  let difference = 0;
  for (let index = 0; index < left.length; index += 1) {
    difference |= left.charCodeAt(index) ^ right.charCodeAt(index);
  }
  return difference === 0;
}

// --- Worker implementations -------------------------------------------------------------------

export class EmailCodeUpstreamError extends Error {
  constructor(readonly code: string) {
    super(code);
  }
}

function workerDependencies(env: WorkerEnv, sql: Sql): EmailCodeDependencies {
  const fetcher = env.EMAIL_CODE_FETCH ?? fetch;
  return {
    store: postgresStore(sql),
    sendCode: (email, code) => sendWithResend(env, fetcher, email, code),
    firebaseUidForEmail: (email) => firebaseUidForEmail(env, fetcher, email),
    customToken: (uid) => firebaseCustomToken(env, uid),
    newCode: randomCode,
    now: () => new Date(),
  };
}

export function postgresStore(sql: Sql): EmailCodeStore {
  return {
    async count(principal, operation, window) {
      const principalHash = await sha256Hex(principal);
      const [row] = window === "minute"
        ? await sql`
            INSERT INTO account_rate_limits (principal_hash, operation, window_start, request_count)
            VALUES (${principalHash}, ${operation}, date_trunc('minute', now()), 1)
            ON CONFLICT (principal_hash, operation, window_start)
            DO UPDATE SET request_count = account_rate_limits.request_count + 1
            RETURNING request_count
          `
        : await sql`
            INSERT INTO account_rate_limits (principal_hash, operation, window_start, request_count)
            VALUES (${principalHash}, ${operation}, date_trunc('day', now()), 1)
            ON CONFLICT (principal_hash, operation, window_start)
            DO UPDATE SET request_count = account_rate_limits.request_count + 1
            RETURNING request_count
          `;
      return Number(row.request_count);
    },
    async save(emailKey, codeHash, expiresAt) {
      await sql`DELETE FROM email_sign_in_codes WHERE expires_at < now() - interval '1 day'`;
      await sql`
        INSERT INTO email_sign_in_codes (email_key, code_hash, expires_at, failed_attempts)
        VALUES (${emailKey}, ${codeHash}, ${expiresAt}, 0)
        ON CONFLICT (email_key) DO UPDATE SET
          code_hash = EXCLUDED.code_hash,
          expires_at = EXCLUDED.expires_at,
          failed_attempts = 0,
          created_at = now()
      `;
    },
    async read(emailKey) {
      const [row] = await sql`
        SELECT code_hash, expires_at, failed_attempts FROM email_sign_in_codes WHERE email_key = ${emailKey}
      `;
      return row
        ? { codeHash: row.code_hash, expiresAt: new Date(row.expires_at), failedAttempts: Number(row.failed_attempts) }
        : null;
    },
    async recordFailure(emailKey) {
      const [row] = await sql`
        UPDATE email_sign_in_codes SET failed_attempts = failed_attempts + 1
        WHERE email_key = ${emailKey}
        RETURNING failed_attempts
      `;
      return row ? Number(row.failed_attempts) : null;
    },
    async consume(emailKey, codeHash) {
      const rows = await sql`
        DELETE FROM email_sign_in_codes
        WHERE email_key = ${emailKey} AND code_hash = ${codeHash} AND expires_at > now()
        RETURNING email_key
      `;
      return rows.length === 1;
    },
    async remove(emailKey) {
      await sql`DELETE FROM email_sign_in_codes WHERE email_key = ${emailKey}`;
    },
  };
}

export async function sendWithResend(
  env: WorkerEnv,
  fetcher: typeof fetch,
  email: string,
  code: string,
): Promise<void> {
  const minutes = CODE_LIFETIME_SECONDS / 60;
  const response = await fetcher("https://api.resend.com/emails", {
    method: "POST",
    headers: {
      Authorization: `Bearer ${env.RESEND_API_KEY}`,
      "Content-Type": "application/json",
    },
    body: JSON.stringify({
      from: env.EMAIL_CODE_FROM,
      to: [email],
      subject: `${code} is your Split Pay code`,
      text: `Your Split Pay sign-in code is ${code}.\n\nIt works for ${minutes} minutes. ` +
        "If you didn't ask for it, you can ignore this email.",
      html: emailHtml(code, minutes),
    }),
    signal: AbortSignal.timeout(EXTERNAL_TIMEOUT_MS),
  });
  if (!response.ok) throw new EmailCodeUpstreamError(`RESEND_${response.status}`);
}

function emailHtml(code: string, minutes: number): string {
  return `<!doctype html><html><body style="margin:0;background:#F5F8F6;font-family:Lato,Arial,sans-serif;color:#0B2B20">
<div style="max-width:480px;margin:0 auto;padding:32px 24px">
<p style="margin:0 0 24px;font-weight:700;letter-spacing:1px;color:#007A4A">SPLIT PAY</p>
<p style="margin:0 0 8px;font-size:17px">Your sign-in code is</p>
<p style="margin:0 0 24px;font-size:40px;line-height:48px;font-weight:700;letter-spacing:8px">${code}</p>
<p style="margin:0;font-size:15px;color:#5B6F66">It works for ${minutes} minutes. If you didn't ask for it, you can ignore this email.</p>
</div></body></html>`;
}

let identityToken: { value: string; expiresAt: number } | undefined;

async function identityAccessToken(env: WorkerEnv, fetcher: typeof fetch): Promise<string> {
  const now = Math.floor(Date.now() / 1000);
  if (identityToken && identityToken.expiresAt > now + 60) return identityToken.value;
  const privateKey = await importPKCS8(env.FIREBASE_SERVICE_ACCOUNT_PRIVATE_KEY!.replace(/\\n/g, "\n"), "RS256");
  const assertion = await new SignJWT({
    scope: "https://www.googleapis.com/auth/identitytoolkit https://www.googleapis.com/auth/cloud-platform",
  })
    .setProtectedHeader({ alg: "RS256", typ: "JWT" })
    .setIssuer(env.FIREBASE_SERVICE_ACCOUNT_EMAIL!)
    .setSubject(env.FIREBASE_SERVICE_ACCOUNT_EMAIL!)
    .setAudience("https://oauth2.googleapis.com/token")
    .setIssuedAt(now)
    .setExpirationTime(now + 3600)
    .sign(privateKey);
  const response = await fetcher("https://oauth2.googleapis.com/token", {
    method: "POST",
    headers: { "Content-Type": "application/x-www-form-urlencoded" },
    body: new URLSearchParams({ grant_type: "urn:ietf:params:oauth:grant-type:jwt-bearer", assertion }),
    signal: AbortSignal.timeout(EXTERNAL_TIMEOUT_MS),
  });
  if (!response.ok) throw new EmailCodeUpstreamError(`OAUTH_${response.status}`);
  const token = await response.json() as { access_token?: string; expires_in?: number };
  if (!token.access_token) throw new EmailCodeUpstreamError("OAUTH_NO_TOKEN");
  identityToken = { value: token.access_token, expiresAt: now + (token.expires_in ?? 3600) };
  return token.access_token;
}

export async function firebaseUidForEmail(env: WorkerEnv, fetcher: typeof fetch, email: string): Promise<string> {
  const accessToken = await identityAccessToken(env, fetcher);
  const call = async (path: string, body: Record<string, unknown>) => {
    const response = await fetcher(`${IDENTITY_TOOLKIT}/projects/${env.FIREBASE_PROJECT_ID}/${path}`, {
      method: "POST",
      headers: { Authorization: `Bearer ${accessToken}`, "Content-Type": "application/json" },
      body: JSON.stringify(body),
      signal: AbortSignal.timeout(EXTERNAL_TIMEOUT_MS),
    });
    if (!response.ok) throw new EmailCodeUpstreamError(`IDENTITY_TOOLKIT_${response.status}`);
    return await response.json() as Record<string, unknown>;
  };

  const lookup = await call("accounts:lookup", { email: [email] });
  const users = Array.isArray(lookup.users) ? lookup.users as Array<Record<string, unknown>> : [];
  const existing = users[0];
  if (existing && typeof existing.localId === "string") {
    if (existing.disabled === true) throw new V2HttpError(403, "ACCOUNT_DISABLED");
    // The person just proved they read this inbox.
    if (existing.emailVerified !== true) {
      await call("accounts:update", { localId: existing.localId, emailVerified: true });
    }
    return existing.localId;
  }
  const created = await call("accounts", { email, emailVerified: true });
  if (typeof created.localId !== "string") throw new EmailCodeUpstreamError("IDENTITY_TOOLKIT_NO_UID");
  return created.localId;
}

export async function firebaseCustomToken(env: WorkerEnv, uid: string): Promise<string> {
  const now = Math.floor(Date.now() / 1000);
  const privateKey = await importPKCS8(env.FIREBASE_SERVICE_ACCOUNT_PRIVATE_KEY!.replace(/\\n/g, "\n"), "RS256");
  return await new SignJWT({ uid })
    .setProtectedHeader({ alg: "RS256", typ: "JWT" })
    .setIssuer(env.FIREBASE_SERVICE_ACCOUNT_EMAIL!)
    .setSubject(env.FIREBASE_SERVICE_ACCOUNT_EMAIL!)
    .setAudience(CUSTOM_TOKEN_AUDIENCE)
    .setIssuedAt(now)
    .setExpirationTime(now + 3600)
    .sign(privateKey);
}
