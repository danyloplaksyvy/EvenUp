import { z } from "zod";
import { V2HttpError } from "../v2/platform";

const userIdSchema = z.string().uuid();

export const sendRequestSchema = z.object({ recipientUserId: userIdSchema }).strict();
export const blockUserSchema = z.object({ userId: userIdSchema }).strict();
export const emptyMutationSchema = z.object({}).strict();

export function parseUuid(value: string): string {
  const parsed = userIdSchema.safeParse(value);
  if (!parsed.success) throw new V2HttpError(400, "INVALID_INPUT");
  return parsed.data;
}

export function normalizeUsername(value: string | null): string | null {
  if (!value) return null;
  const username = value.trim().toLowerCase();
  if (!/^[a-z][a-z0-9_]{1,22}[a-z0-9]$/u.test(username) || username.includes("__")) return null;
  return username;
}

export function parseInviteToken(value: string): string {
  if (!/^[A-Za-z0-9_-]{43}$/u.test(value)) throw new V2HttpError(404, "INVITE_UNAVAILABLE");
  return value;
}

export function decodeInviteToken(value: string): Uint8Array {
  const token = parseInviteToken(value);
  const base64 = token.replaceAll("-", "+").replaceAll("_", "/");
  try {
    const binary = atob(base64.padEnd(44, "="));
    const bytes = Uint8Array.from(binary, (character) => character.charCodeAt(0));
    if (bytes.length !== 32) throw new Error("token");
    return bytes;
  } catch {
    throw new V2HttpError(404, "INVITE_UNAVAILABLE");
  }
}
