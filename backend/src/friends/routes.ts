import type { ZodType } from "zod";
import {
  database,
  jsonResult,
  problem,
  requireActiveAccount,
  requireFeature,
  safeJson,
  V2HttpError,
} from "../v2/platform";
import type { ServiceResult } from "../v2/platform";
import type { VerifiedIdentity, WorkerEnv } from "../v2/types";
import {
  avatarObjectKey,
  blockUser,
  consumeInvite,
  createInvite,
  listBlockedUsers,
  listFriendRequests,
  listFriends,
  removeFriend,
  resolveFriendRequest,
  resolveInvite,
  runSocialMaintenance,
  searchExactUsername,
  sendFriendRequest,
  unblockUser,
} from "./services";
import {
  blockUserSchema,
  emptyMutationSchema,
  normalizeUsername,
  parseInviteToken,
  parseUuid,
  sendRequestSchema,
} from "./validation";

export function isFriendsPath(path: string): boolean {
  return path === "/v2/friends" ||
    path === "/v2/friend-requests" ||
    path.startsWith("/v2/friend-requests/") ||
    path.startsWith("/v2/friends/") ||
    path === "/v2/blocks" ||
    path.startsWith("/v2/blocks/") ||
    path === "/v2/friend-invites" ||
    path.startsWith("/v2/friend-invites/") ||
    path === "/v2/users/search" ||
    /^\/v2\/users\/[^/]+\/avatar$/u.test(path);
}

export async function handleFriendsRequest(
  request: Request,
  env: WorkerEnv,
  identity: VerifiedIdentity,
  requestId: string,
): Promise<Response> {
  let sql;
  try {
    requireFeature(env.ACCOUNT_FOUNDATION_ENABLED, "ACCOUNT_FOUNDATION_DISABLED");
    requireFeature(env.FRIENDS_ENABLED, "FRIENDS_DISABLED");
    sql = database(env);
    const account = await requireActiveAccount(sql, identity);
    const context = { sql, account, env };
    const url = new URL(request.url);
    const path = url.pathname;
    let result;

    if (request.method === "GET" && path === "/v2/friends") {
      result = await listFriends(context, url);
    } else if (request.method === "GET" && path === "/v2/friend-requests") {
      result = await listFriendRequests(context, url);
    } else if (request.method === "POST" && path === "/v2/friend-requests") {
      const body = await parsedBody(request, sendRequestSchema);
      result = await sendFriendRequest(context, request, body.recipientUserId);
    } else if (request.method === "GET" && path === "/v2/blocks") {
      result = await listBlockedUsers(context, url);
    } else if (request.method === "POST" && path === "/v2/blocks") {
      const body = await parsedBody(request, blockUserSchema);
      result = await blockUser(context, request, body.userId);
    } else if (request.method === "POST" && path === "/v2/friend-invites") {
      await parsedEmptyBody(request);
      result = await createInvite(context, request);
    } else if (request.method === "GET" && path === "/v2/users/search") {
      const username = normalizeUsername(url.searchParams.get("username"));
      if (!username) throw new V2HttpError(400, "INVALID_INPUT");
      result = await searchExactUsername(context, username);
    } else {
      result = await handleParameterizedRoute(request, context, path);
    }
    return result instanceof Response ? result : jsonResult(result, requestId);
  } catch (error) {
    if (error instanceof V2HttpError) return problem(error, requestId);
    console.error(JSON.stringify({
      event: "social_request_failed",
      requestId,
      route: safeRouteName(new URL(request.url).pathname),
      status: 500,
      code: "INTERNAL_ERROR",
    }));
    return problem(new V2HttpError(500, "INTERNAL_ERROR"), requestId);
  } finally {
    if (sql) await sql.end();
  }
}

async function handleParameterizedRoute(
  request: Request,
  context: Parameters<typeof listFriends>[0],
  path: string,
): Promise<ServiceResult | Response> {
  let match = path.match(/^\/v2\/friend-requests\/([^/]+)\/(accept|decline)$/u);
  if (match && request.method === "POST") {
    await parsedEmptyBody(request);
    return resolveFriendRequest(
      context,
      request,
      parseUuid(match[1]),
      match[2] === "accept" ? "ACCEPT" : "DECLINE",
    );
  }
  match = path.match(/^\/v2\/friend-requests\/([^/]+)$/u);
  if (match && request.method === "DELETE") {
    return resolveFriendRequest(context, request, parseUuid(match[1]), "CANCEL");
  }
  match = path.match(/^\/v2\/friends\/([^/]+)$/u);
  if (match && request.method === "DELETE") {
    return removeFriend(context, request, parseUuid(match[1]));
  }
  match = path.match(/^\/v2\/blocks\/([^/]+)$/u);
  if (match && request.method === "DELETE") {
    return unblockUser(context, request, parseUuid(match[1]));
  }
  match = path.match(/^\/v2\/friend-invites\/([^/]+)(?:\/(accept|decline))?$/u);
  if (match) {
    const token = parseInviteToken(match[1]);
    if (!match[2] && request.method === "GET") return resolveInvite(context, token);
    if (match[2] && request.method === "POST") {
      await parsedEmptyBody(request);
      return consumeInvite(context, request, token, match[2] === "accept" ? "ACCEPT" : "DECLINE");
    }
  }
  match = path.match(/^\/v2\/users\/([^/]+)\/avatar$/u);
  if (match && request.method === "GET") {
    const objectKey = await avatarObjectKey(context, parseUuid(match[1]));
    const object = await context.env.PROFILE_AVATARS?.get(objectKey);
    if (!object) throw new V2HttpError(404, "AVATAR_NOT_FOUND");
    return new Response(object.body, {
      status: 200,
      headers: {
        "Content-Type": object.httpMetadata?.contentType ?? "application/octet-stream",
        "Cache-Control": "private, max-age=300",
        "X-Content-Type-Options": "nosniff",
      },
    });
  }
  throw new V2HttpError(404, "NOT_FOUND");
}

async function parsedBody<T>(request: Request, schema: ZodType<T>): Promise<T> {
  const result = schema.safeParse(await safeJson(request));
  if (!result.success) throw new V2HttpError(400, "INVALID_INPUT");
  return result.data;
}

async function parsedEmptyBody(request: Request): Promise<void> {
  if (!request.body) return;
  await parsedBody(request, emptyMutationSchema);
}

export function safeRouteName(path: string): string {
  if (path.startsWith("/v2/friend-invites/")) return "/v2/friend-invites/:token";
  if (/^\/v2\/users\/[^/]+\/avatar$/u.test(path)) return "/v2/users/:userId/avatar";
  if (path.startsWith("/v2/friend-requests/")) return "/v2/friend-requests/:requestId";
  if (path.startsWith("/v2/friends/")) return "/v2/friends/:userId";
  if (path.startsWith("/v2/blocks/")) return "/v2/blocks/:userId";
  return path;
}

export async function runFriendsMaintenance(env: WorkerEnv): Promise<void> {
  if (env.ACCOUNT_FOUNDATION_ENABLED !== "true" || env.FRIENDS_ENABLED !== "true") return;
  const sql = database(env, 1);
  try {
    await runSocialMaintenance(sql);
  } finally {
    await sql.end();
  }
}

export function publicInviteLanding(request: Request): Response | null {
  const url = new URL(request.url);
  if (request.method !== "GET" || !/^\/i\/[A-Za-z0-9_-]{43}$/u.test(url.pathname)) return null;
  return new Response(`<!doctype html><html lang="en"><head><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1"><title>Split Pay invitation</title></head><body><main><h1>Open this invitation in Split Pay</h1><p>Sign in in the Split Pay app to view and respond to this invitation.</p><p><a href="https://play.google.com/store/apps/details?id=com.dps.setry">Get Setry</a></p></main></body></html>`, {
    status: 200,
    headers: {
      "Content-Type": "text/html; charset=UTF-8",
      "Cache-Control": "no-store",
      "Referrer-Policy": "no-referrer",
      "X-Content-Type-Options": "nosniff",
    },
  });
}
