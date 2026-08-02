import legacyWorker, { handleRequest as handleLegacyRequest } from "./index.js";
import { handleV2Request } from "./v2/router";
import { runAccountMaintenance } from "./v2/account";
import { publicInviteLanding, runFriendsMaintenance } from "./friends/routes";
import type { WorkerEnv } from "./v2/types";

export default {
  async fetch(request: Request, env: WorkerEnv): Promise<Response> {
    const url = new URL(request.url);
    const inviteLanding = publicInviteLanding(request);
    if (inviteLanding) return inviteLanding;
    const v2Response = await handleV2Request(request, env, handleLegacyRequest);
    if (v2Response) return v2Response;

    const isLegacyAnonymousAiOrReceipt = request.method === "POST" &&
      ["/v1/expenses/interpret", "/v1/receipts/parse"].includes(url.pathname);
    if (isLegacyAnonymousAiOrReceipt && env.ALLOW_ANONYMOUS_AI_RECEIPT === "false") {
      const requestId = safeRequestId(request.headers.get("X-Request-Id"));
      return new Response(JSON.stringify({
        error: {
          code: "AUTHENTICATED_V2_REQUIRED",
          message: "Sign in with Google and update the app to continue.",
        },
        requestId,
      }), {
        status: 401,
        headers: {
          "Content-Type": "application/json",
          "X-Request-Id": requestId,
        },
      });
    }
    return legacyWorker.fetch(request, env);
  },
  async scheduled(_controller: unknown, env: WorkerEnv): Promise<void> {
    await runAccountMaintenance(env);
    await runFriendsMaintenance(env);
  },
};

function safeRequestId(candidate: string | null): string {
  return candidate && /^[A-Za-z0-9._:-]{1,128}$/u.test(candidate)
    ? candidate
    : `worker-${crypto.randomUUID()}`;
}
