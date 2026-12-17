import { SignJWT, importPKCS8 } from "jose";
import type { Sql } from "postgres";
import { balanceRows } from "./balances";
import { currencyDigits } from "./money";
import { database } from "./platform";
import type { WorkerEnv } from "./types";

// Push notifications (Redesign v2 Phase 3g). Sent only from the outbox, never inline in a
// request: a mutation writes an outbox row in its transaction; the queue consumer (or the
// cron sweeper) claims pending rows and sends them through FCM HTTP v1.

export const PUSH_EVENT_TYPES = ["PAYMENT_RECORDED", "PAYMENT_NOT_RECEIVED", "PAYMENT_REMINDER"] as const;
const CLAIM_BATCH = 50;
/** A notification older than this is no longer news; it is claimed without sending. */
const STALE_AFTER_HOURS = 24;
const FCM_TIMEOUT_MS = 10_000;

export interface PushMessage {
  title: string;
  body: string;
  /** String-only data for the app: what to open on tap. */
  data: Record<string, string>;
}

export type PushSendResult = "SENT" | "UNREGISTERED" | "FAILED";

export interface PushSender {
  send(token: string, message: PushMessage): Promise<PushSendResult>;
}

export interface PushRunSummary {
  claimed: number;
  sent: number;
  skipped: number;
  failed: number;
  removedDevices: number;
}

/** Wakes the queue consumer (or processes inline when no queue is bound) after a mutation. */
export async function notifyOutbox(env: WorkerEnv): Promise<void> {
  if (env.OUTBOX_QUEUE) {
    await env.OUTBOX_QUEUE.send({ kind: "push" });
  } else {
    await runPushDelivery(env);
  }
}

/** Queue consumer and cron sweeper entry point. Does nothing until FCM is configured. */
export async function runPushDelivery(env: WorkerEnv): Promise<PushRunSummary | null> {
  const sender = fcmSender(env);
  if (!sender || !env.HYPERDRIVE?.connectionString) return null;
  const sql = database(env, 2);
  try {
    const summary = await deliverPendingPushes(sql, sender);
    if (summary.claimed > 0) {
      console.log(JSON.stringify({ event: "push_delivery_completed", ...summary }));
    }
    return summary;
  } finally {
    await sql.end({ timeout: 1 }).catch(() => undefined);
  }
}

/**
 * Claims pending push rows, renders each from the current state (a payment confirmed in the
 * meantime, or a balance settled, sends nothing) and sends to each of the audience's devices.
 */
export async function deliverPendingPushes(sql: Sql | any, sender: PushSender): Promise<PushRunSummary> {
  const summary: PushRunSummary = { claimed: 0, sent: 0, skipped: 0, failed: 0, removedDevices: 0 };
  const rows = await sql`
    UPDATE outbox_events o
    SET push_claimed_at = now()
    WHERE o.id IN (
      SELECT id FROM outbox_events
      WHERE push_claimed_at IS NULL AND event_type IN ${sql([...PUSH_EVENT_TYPES])}
      ORDER BY created_at, id
      LIMIT ${CLAIM_BATCH}
      FOR UPDATE SKIP LOCKED
    )
    RETURNING o.id::text, o.event_type, o.aggregate_id::text, o.actor_user_id::text, o.payload, o.created_at
  `;
  summary.claimed = rows.length;
  for (const row of rows as any[]) {
    const ageHours = (Date.now() - new Date(row.created_at).getTime()) / 3_600_000;
    const audience = typeof row.payload?.audienceUserId === "string" ? row.payload.audienceUserId : null;
    const message = audience && ageHours <= STALE_AFTER_HOURS
      ? await renderPush(sql, row.event_type, row.aggregate_id, row.actor_user_id, audience)
      : null;
    if (!message || !audience) {
      summary.skipped += 1;
      continue;
    }
    const devices = await sql`SELECT id::text, fcm_token FROM push_devices WHERE user_id = ${audience}::uuid`;
    for (const device of devices as any[]) {
      const result = await sender.send(String(device.fcm_token), message);
      if (result === "SENT") summary.sent += 1;
      else if (result === "FAILED") summary.failed += 1;
      else {
        // FCM says the token is gone (app uninstalled or data cleared): forget it.
        await sql`DELETE FROM push_devices WHERE id = ${device.id}::uuid`;
        summary.removedDevices += 1;
      }
    }
  }
  return summary;
}

async function renderPush(
  sql: Sql | any,
  eventType: string,
  aggregateId: string,
  actorUserId: string,
  audienceUserId: string,
): Promise<PushMessage | null> {
  const [actor] = await sql`SELECT display_name FROM profiles WHERE user_id = ${actorUserId}::uuid`;
  if (!actor) return null;
  const name = String(actor.display_name);
  const data = { type: eventType, friendUserId: actorUserId };

  if (eventType === "PAYMENT_REMINDER") {
    // What the audience owes the sender now; nothing owed any more means no reminder.
    const owed = (await balanceRows(sql, actorUserId, audienceUserId)).filter((row) => row.amountMinor > 0n);
    if (owed.length === 0) return null;
    const amounts = owed.map((row) => formatMinor(row.amountMinor, row.currency)).join(" and ");
    return { title: `Reminder from ${name}`, body: `You owe ${name} ${amounts}. Settle up in Split Pay.`, data };
  }

  const [payment] = await sql`
    SELECT from_user_id::text, to_user_id::text, amount_minor::text, currency::text, status
    FROM payments WHERE id = ${aggregateId}::uuid
  `;
  if (!payment) return null;
  const money = formatMinor(BigInt(payment.amount_minor), String(payment.currency));
  const paymentData = { ...data, paymentId: aggregateId };
  if (eventType === "PAYMENT_RECORDED") {
    // Already confirmed, undone or rejected: the note in Activity is enough.
    if (payment.status !== "RECORDED") return null;
    return payment.from_user_id === actorUserId
      ? { title: `${name} paid you ${money}`, body: "Confirm you got it, or mark it not received.", data: paymentData }
      : { title: `${name} recorded your payment`, body: `You paid ${name} ${money}. Confirm it in Split Pay.`, data: paymentData };
  }
  if (eventType === "PAYMENT_NOT_RECEIVED") {
    return { title: `${name} didn't receive ${money}`, body: "The payment was taken off your balance.", data: paymentData };
  }
  return null;
}

/** "€24.00" from integer minor units, without floating point. */
export function formatMinor(minor: bigint, currency: string): string {
  const digits = currencyDigits(currency);
  const negative = minor < 0n;
  const digitsText = (negative ? -minor : minor).toString().padStart(digits + 1, "0");
  const decimal = digits === 0 ? digitsText : `${digitsText.slice(0, -digits)}.${digitsText.slice(-digits)}`;
  const formatter = new Intl.NumberFormat("en", {
    style: "currency",
    currency,
    minimumFractionDigits: digits,
    maximumFractionDigits: digits,
  });
  // Intl formats decimal strings exactly; the cast covers older TypeScript lib typings.
  return formatter.format(`${negative ? "-" : ""}${decimal}` as unknown as number);
}

// ---------------------------------------------------------------------------------------------
// FCM HTTP v1 with the Firebase service account already used for account revocation.

let messagingToken: { value: string; expiresAt: number } | null = null;

export function fcmSender(env: WorkerEnv): PushSender | null {
  if (!env.FIREBASE_PROJECT_ID || !env.FIREBASE_SERVICE_ACCOUNT_EMAIL || !env.FIREBASE_SERVICE_ACCOUNT_PRIVATE_KEY) {
    return null;
  }
  const fetcher = env.FCM_FETCH ?? fetch;
  const endpoint = `https://fcm.googleapis.com/v1/projects/${encodeURIComponent(env.FIREBASE_PROJECT_ID)}/messages:send`;
  return {
    async send(token, message) {
      try {
        const accessToken = await messagingAccessToken(env, fetcher);
        const response = await fetcher(endpoint, {
          method: "POST",
          headers: { Authorization: `Bearer ${accessToken}`, "Content-Type": "application/json" },
          body: JSON.stringify({
            message: {
              token,
              notification: { title: message.title, body: message.body },
              data: message.data,
              android: { priority: "HIGH", notification: { channel_id: "payments" } },
            },
          }),
          signal: AbortSignal.timeout(FCM_TIMEOUT_MS),
        });
        if (response.ok) return "SENT";
        const failure = await response.json().catch(() => ({})) as {
          error?: { status?: string; message?: string; details?: Array<{ errorCode?: string }> };
        };
        const codes = [failure.error?.status, ...(failure.error?.details ?? []).map((detail) => detail.errorCode)];
        if (response.status === 404 || codes.includes("UNREGISTERED")) return "UNREGISTERED";
        logSendFailure("send", response.status, codes, failure.error?.message);
        return "FAILED";
      } catch (error) {
        logSendFailure(error instanceof FcmTokenError ? "oauth" : "send", error instanceof FcmTokenError ? error.httpStatus : 0, [
          error instanceof FcmTokenError ? error.code : error instanceof Error ? error.name : "UNKNOWN",
        ]);
        return "FAILED";
      }
    },
  };
}

// Logs only error codes: never the device token, the message or the account.
function logSendFailure(
  stage: "oauth" | "send",
  httpStatus: number,
  codes: Array<string | undefined>,
  reason?: string,
): void {
  console.error(JSON.stringify({
    event: "push_send_failed",
    stage,
    httpStatus,
    codes: codes.filter((code): code is string => typeof code === "string").slice(0, 4),
    // Google's own explanation (for example a missing IAM permission); it names no user or token.
    reason: typeof reason === "string" ? reason.slice(0, 200) : undefined,
  }));
}

class FcmTokenError extends Error {
  constructor(readonly code: string, readonly httpStatus: number) {
    super(code);
  }
}

async function messagingAccessToken(env: WorkerEnv, fetcher: typeof fetch): Promise<string> {
  const now = Math.floor(Date.now() / 1000);
  if (messagingToken && messagingToken.expiresAt > now + 60) return messagingToken.value;
  const privateKey = await importPKCS8(env.FIREBASE_SERVICE_ACCOUNT_PRIVATE_KEY!.replace(/\\n/g, "\n"), "RS256");
  const assertion = await new SignJWT({ scope: "https://www.googleapis.com/auth/firebase.messaging" })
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
    signal: AbortSignal.timeout(FCM_TIMEOUT_MS),
  });
  if (!response.ok) {
    const failure = await response.json().catch(() => ({})) as { error?: string };
    throw new FcmTokenError(typeof failure.error === "string" ? failure.error : "FCM_TOKEN_UNAVAILABLE", response.status);
  }
  const token = await response.json() as { access_token?: string; expires_in?: number };
  if (!token.access_token) throw new FcmTokenError("FCM_TOKEN_UNAVAILABLE", response.status);
  messagingToken = { value: token.access_token, expiresAt: now + (token.expires_in ?? 3600) };
  return token.access_token;
}
