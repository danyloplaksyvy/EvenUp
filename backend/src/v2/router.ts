import { AuthenticationError, verifyAppCheck, verifyFirebaseIdentity } from "./auth";
import { handleAccountRequest } from "./account";
import { handleFriendsRequest, isFriendsPath } from "../friends/routes";
import { handleExpenseRequest, isExpensePath } from "./expense";
import { handleActivityRequest, isActivityPath } from "./activity";
import { handleBalancesRequest, isBalancesPath } from "./balances";
import { handleGroupsRequest, isGroupsPath } from "./groups";
import { handleEmailCodeRequest, isEmailCodePath } from "./email-code";
import { handleRevenueCatWebhook, isRevenueCatWebhookPath } from "./revenuecat";
import {
  handleEntitlementsRequest,
  handleGuardedAiRequest,
  isEntitlementsPath,
  proGatingEnabled,
} from "./entitlements";
import type {
  AppCheckVerification,
  FirebaseClaimChecks,
  VerifiedIdentity,
  WorkerEnv,
} from "./types";

type LegacyHandler = (request: Request, env: WorkerEnv) => Promise<Response>;
type AppCheckVerifier = typeof verifyAppCheck;
type IdentityVerifier = typeof verifyFirebaseIdentity;
type AccountHandler = typeof handleAccountRequest;
type FriendsHandler = typeof handleFriendsRequest;
type ExpenseHandler = typeof handleExpenseRequest;
type ActivityHandler = typeof handleActivityRequest;
type BalancesHandler = typeof handleBalancesRequest;
type GroupsHandler = typeof handleGroupsRequest;
type EmailCodeHandler = typeof handleEmailCodeRequest;
type EntitlementsHandler = typeof handleEntitlementsRequest;
type GuardedAiHandler = typeof handleGuardedAiRequest;

export interface V2RouterDependencies {
  verifyAppCheck: AppCheckVerifier;
  verifyFirebaseIdentity: IdentityVerifier;
  handleRevenueCatWebhook?: typeof handleRevenueCatWebhook;
  handleAccountRequest?: AccountHandler;
  handleFriendsRequest?: FriendsHandler;
  handleExpenseRequest?: ExpenseHandler;
  handleActivityRequest?: ActivityHandler;
  handleBalancesRequest?: BalancesHandler;
  handleGroupsRequest?: GroupsHandler;
  handleEmailCodeRequest?: EmailCodeHandler;
  handleEntitlementsRequest?: EntitlementsHandler;
  handleGuardedAiRequest?: GuardedAiHandler;
}

const protectedRoutes = new Map<string, string>([
  ["POST /v2/ai/jobs", "/v1/expenses/interpret"],
  ["POST /v2/receipts/parse", "/v1/receipts/parse"],
]);

export async function handleV2Request(
  request: Request,
  env: WorkerEnv,
  legacyHandler: LegacyHandler,
  dependencies: V2RouterDependencies = {
    verifyAppCheck,
    verifyFirebaseIdentity,
    handleAccountRequest,
    handleFriendsRequest,
    handleExpenseRequest,
    handleActivityRequest,
    handleBalancesRequest,
    handleGroupsRequest,
  },
): Promise<Response | null> {
  const url = new URL(request.url);
  if (!url.pathname.startsWith("/v2/")) return null;

  const requestId = safeRequestId(request.headers.get("X-Request-Id"));
  const legacyPath = protectedRoutes.get(`${request.method} ${url.pathname}`);
  const isAccountRoute = isAccountPath(url.pathname);
  const isFriendsRoute = isFriendsPath(url.pathname);
  const isExpenseRoute = isExpensePath(url.pathname);
  const isActivityRoute = isActivityPath(url.pathname);
  const isBalancesRoute = isBalancesPath(url.pathname);
  const isGroupsRoute = isGroupsPath(url.pathname);
  const isEmailCodeRoute = isEmailCodePath(url.pathname);
  const isEntitlementsRoute = isEntitlementsPath(url.pathname);
  if (isRevenueCatWebhookPath(url.pathname)) {
    // Server to server: RevenueCat has no App Check token or Firebase session; the shared
    // webhook secret is checked instead.
    const response = await (dependencies.handleRevenueCatWebhook ?? handleRevenueCatWebhook)(request, env, requestId);
    return withResponseHeader(response, "X-Request-Id", requestId);
  }
  if (!legacyPath && !isAccountRoute && !isFriendsRoute && !isExpenseRoute && !isActivityRoute && !isBalancesRoute &&
      !isGroupsRoute && !isEmailCodeRoute && !isEntitlementsRoute) {
    return problem(404, "NOT_FOUND", requestId);
  }

  let appCheck: AppCheckVerification = {
    tokenPresent: request.headers.has("X-Firebase-AppCheck"),
    valid: false,
    enforced: env.APP_CHECK_ENFORCED === "true",
    code: "APP_CHECK_MISSING",
  };
  let identity: VerifiedIdentity | undefined;
  try {
    appCheck = await dependencies.verifyAppCheck(request, env);
    if (isEmailCodeRoute) {
      // Signing in: there is no Firebase session yet, so only App Check guards these two routes.
      const response = await (dependencies.handleEmailCodeRequest ?? handleEmailCodeRequest)(request, env, requestId);
      return withResponseHeader(response, "X-Request-Id", requestId);
    }
    identity = await dependencies.verifyFirebaseIdentity(request, env);
    let response: Response;
    if (legacyPath && proGatingEnabled(env)) {
      // Phase 7a: receipt scan needs PRO; Describe it is free up to the monthly allowance.
      response = await (dependencies.handleGuardedAiRequest ?? handleGuardedAiRequest)(
        request, legacyPath, env, identity, requestId,
        (allowed) => legacyHandler(rewritePath(allowed, legacyPath, requestId), env),
      );
    } else if (legacyPath) {
      response = await legacyHandler(rewritePath(request, legacyPath, requestId), env);
    } else if (isEntitlementsRoute) {
      response = await (dependencies.handleEntitlementsRequest ?? handleEntitlementsRequest)(request, env, identity, requestId);
    } else if (isGroupsRoute) {
      response = await (dependencies.handleGroupsRequest ?? handleGroupsRequest)(request, env, identity, requestId);
    } else if (isBalancesRoute) {
      response = await (dependencies.handleBalancesRequest ?? handleBalancesRequest)(request, env, identity, requestId);
    } else if (isFriendsRoute) {
      response = await (dependencies.handleFriendsRequest ?? handleFriendsRequest)(request, env, identity, requestId);
    } else if (isExpenseRoute) {
      response = await (dependencies.handleExpenseRequest ?? handleExpenseRequest)(request, env, identity, requestId);
    } else if (isActivityRoute) {
      response = await (dependencies.handleActivityRequest ?? handleActivityRequest)(request, env, identity, requestId);
    } else {
      response = await (dependencies.handleAccountRequest ?? handleAccountRequest)(request, env, identity, requestId);
    }
    const withRequestId = withResponseHeader(response, "X-Request-Id", requestId);
    logAuthBoundary({
      requestId,
      route: safeLogRoute(url.pathname),
      status: response.status,
      code: response.ok ? "AUTHENTICATED_REQUEST_ALLOWED" : "UPSTREAM_REQUEST_FAILED",
      provider: identity.provider,
      claimChecks: identity.claimChecks,
      appCheck,
    });
    return withRequestId;
  } catch (error) {
    if (error instanceof AuthenticationError) {
      logAuthBoundary({
        requestId,
        route: safeLogRoute(url.pathname),
        status: error.status,
        code: error.code,
        provider: identity?.provider ?? error.provider,
        claimChecks: identity?.claimChecks ?? error.claimChecks,
        appCheck,
      });
      return problem(error.status, error.code, requestId);
    }
    console.error(JSON.stringify({
      event: "authenticated_request_failed",
      requestId,
      route: safeLogRoute(url.pathname),
      status: 500,
      code: "INTERNAL_ERROR",
    }));
    return problem(500, "INTERNAL_ERROR", requestId);
  }
}

function isAccountPath(path: string): boolean {
  return path === "/v2/account" ||
    path === "/v2/account/bootstrap" ||
    path === "/v2/account/deletion/cancel" ||
    path === "/v2/profile" ||
    path === "/v2/profile/avatar" ||
    path === "/v2/profile/character" ||
    path === "/v2/profile/avatar/google-import" ||
    (path.startsWith("/v2/usernames/") && path.endsWith("/availability"));
}

function rewritePath(request: Request, path: string, requestId: string): Request {
  const url = new URL(request.url);
  url.pathname = path;
  const rewritten = new Request(url, request);
  rewritten.headers.set("X-Request-Id", requestId);
  return rewritten;
}

function problem(status: number, code: string, requestId: string): Response {
  return new Response(JSON.stringify({
    error: { code, message: userMessage(code) },
    requestId,
  }), {
    status,
    headers: {
      "Content-Type": "application/json",
      "X-Request-Id": requestId,
    },
  });
}

function userMessage(code: string): string {
  switch (code) {
    case "AUTH_REQUIRED":
      return "Sign in with Google to continue.";
    case "APP_CHECK_REQUIRED":
    case "INVALID_APP_CHECK_TOKEN":
      return "This app installation could not be verified.";
    case "AUTH_NOT_CONFIGURED":
    case "APP_CHECK_NOT_CONFIGURED":
      return "Authentication is temporarily unavailable.";
    case "NOT_FOUND":
      return "Not found.";
    case "ACCOUNT_FOUNDATION_DISABLED":
    case "DATABASE_UNAVAILABLE":
      return "Account services are temporarily unavailable.";
    default:
      return "Authentication could not be completed.";
  }
}

function safeRequestId(candidate: string | null): string {
  return candidate && /^[A-Za-z0-9._:-]{1,128}$/u.test(candidate)
    ? candidate
    : `worker-${crypto.randomUUID()}`;
}

function safeLogRoute(path: string): string {
  if (path.startsWith("/v2/friend-invites/")) return "/v2/friend-invites/:token";
  if (path.startsWith("/v2/friend-requests/")) return "/v2/friend-requests/:requestId";
  if (/^\/v2\/users\/[^/]+\/avatar$/u.test(path)) return "/v2/users/:userId/avatar";
  if (path.startsWith("/v2/friends/")) return "/v2/friends/:userId";
  if (path.startsWith("/v2/blocks/")) return "/v2/blocks/:userId";
  if (path.startsWith("/v2/expenses/")) return "/v2/expenses/:expenseId";
  if (path.startsWith("/v2/groups/")) return path.replace(/^\/v2\/groups\/[^/]+/u, "/v2/groups/:groupId");
  return path;
}

function withResponseHeader(response: Response, name: string, value: string): Response {
  const headers = new Headers(response.headers);
  headers.set(name, value);
  return new Response(response.body, {
    status: response.status,
    statusText: response.statusText,
    headers,
  });
}

function logAuthBoundary(event: {
  requestId: string;
  route: string;
  status: number;
  code: string;
  provider: VerifiedIdentity["provider"];
  claimChecks: FirebaseClaimChecks;
  appCheck: AppCheckVerification;
}): void {
  console.log(JSON.stringify({
    event: "auth_boundary",
    requestId: event.requestId,
    route: event.route,
    status: event.status,
    code: event.code,
    provider: event.provider,
    tokenClaims: event.claimChecks,
    appCheck: {
      tokenPresent: event.appCheck.tokenPresent,
      valid: event.appCheck.valid,
      enforced: event.appCheck.enforced,
      code: event.appCheck.code,
    },
  }));
}
