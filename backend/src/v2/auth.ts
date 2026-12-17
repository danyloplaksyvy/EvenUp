import { createRemoteJWKSet, jwtVerify, type JWTPayload } from "jose";
import type {
  AppCheckVerification,
  FirebaseClaimChecks,
  VerifiedIdentity,
  WorkerEnv,
} from "./types";

const firebaseKeys = createRemoteJWKSet(
  new URL("https://www.googleapis.com/service_accounts/v1/jwk/securetoken@system.gserviceaccount.com"),
);
const appCheckKeys = createRemoteJWKSet(new URL("https://firebaseappcheck.googleapis.com/v1/jwks"));

export class AuthenticationError extends Error {
  constructor(
    readonly code: string,
    readonly status = 401,
    readonly provider: VerifiedIdentity["provider"] = "UNKNOWN",
    readonly claimChecks: FirebaseClaimChecks = emptyClaimChecks(),
  ) {
    super(code);
  }
}

export async function verifyFirebaseIdentity(
  request: Request,
  env: WorkerEnv,
  verifyToken: typeof jwtVerify = jwtVerify,
): Promise<VerifiedIdentity> {
  const projectId = env.FIREBASE_PROJECT_ID;
  if (!projectId) throw new AuthenticationError("AUTH_NOT_CONFIGURED", 503);
  const authorization = request.headers.get("Authorization");
  if (!authorization?.startsWith("Bearer ")) throw new AuthenticationError("AUTH_REQUIRED");
  const token = authorization.slice("Bearer ".length).trim();
  if (!token) throw new AuthenticationError("AUTH_REQUIRED");

  let payload: JWTPayload;
  let protectedHeader: { alg?: string; kid?: string };
  try {
    ({ payload, protectedHeader } = await verifyToken(token, firebaseKeys, {
      algorithms: ["RS256"],
      issuer: `https://securetoken.google.com/${projectId}`,
      audience: projectId,
      clockTolerance: 5,
      requiredClaims: ["sub", "iat", "exp", "aud", "iss"],
    }));
  } catch {
    throw new AuthenticationError("INVALID_TOKEN");
  }

  const now = Math.floor(Date.now() / 1000);
  const firebase = payload.firebase as {
    sign_in_provider?: string;
  } | undefined;
  // Email-code sign-in uses a custom token the Worker mints only after a correct code, for a
  // Firebase user whose email it has just verified (see email-code.ts).
  const provider = providerCategory(firebase?.sign_in_provider, payload.email_verified === true);
  const claimChecks: FirebaseClaimChecks = {
    algorithmAllowed: protectedHeader.alg === "RS256",
    keyResolved: typeof protectedHeader.kid === "string" && protectedHeader.kid.length > 0,
    issuerValid: payload.iss === `https://securetoken.google.com/${projectId}`,
    audienceValid: payload.aud === projectId ||
      (Array.isArray(payload.aud) && payload.aud.includes(projectId)),
    subjectPresent: typeof payload.sub === "string" && inRange(payload.sub.length, 1, 128),
    issuedAtValid: typeof payload.iat === "number" && payload.iat <= now + 5,
    expiryValid: typeof payload.exp === "number" && payload.exp > now - 5,
    emailPresent: typeof payload.email === "string",
    emailVerified: payload.email_verified === true,
  };
  if (!claimChecks.subjectPresent) {
    throw new AuthenticationError("INVALID_SUBJECT", 401, provider, claimChecks);
  }
  if (!claimChecks.issuedAtValid) {
    throw new AuthenticationError("INVALID_ISSUED_AT", 401, provider, claimChecks);
  }
  if (provider !== "GOOGLE" && provider !== "EMAIL") {
    throw new AuthenticationError("GOOGLE_PROVIDER_REQUIRED", 403, provider, claimChecks);
  }
  return {
    principal: payload.sub!,
    issuedAt: payload.iat as number,
    authenticatedAt: typeof payload.auth_time === "number" ? payload.auth_time : payload.iat as number,
    provider,
    displayName: cleanClaim(payload.name, 80),
    photoUrl: safeGooglePhoto(payload.picture),
    // In memory only, for opt-in contacts discovery; never persisted or logged.
    verifiedEmail: claimChecks.emailVerified && typeof payload.email === "string" ? payload.email : undefined,
    claimChecks,
  };
}

export function requireRecentAuthentication(
  identity: VerifiedIdentity,
  maximumAgeSeconds = 300,
): void {
  const age = Math.floor(Date.now() / 1000) - identity.authenticatedAt;
  if (age < 0 || age > maximumAgeSeconds) {
    throw new AuthenticationError(
      "RECENT_AUTHENTICATION_REQUIRED",
      401,
      identity.provider,
      identity.claimChecks,
    );
  }
}

export async function verifyAppCheck(
  request: Request,
  env: WorkerEnv,
  verifyToken: typeof jwtVerify = jwtVerify,
): Promise<AppCheckVerification> {
  const enforced = env.APP_CHECK_ENFORCED === "true";
  const token = request.headers.get("X-Firebase-AppCheck");
  if (!token) {
    if (enforced) throw new AuthenticationError("APP_CHECK_REQUIRED", 403);
    return { tokenPresent: false, valid: false, enforced, code: "APP_CHECK_MISSING" };
  }
  if (!env.APP_CHECK_AUDIENCE || !env.APP_CHECK_ISSUER) {
    if (enforced) throw new AuthenticationError("APP_CHECK_NOT_CONFIGURED", 503);
    return { tokenPresent: true, valid: false, enforced, code: "APP_CHECK_NOT_CONFIGURED" };
  }
  try {
    await verifyToken(token, appCheckKeys, {
      algorithms: ["RS256"],
      audience: env.APP_CHECK_AUDIENCE,
      issuer: env.APP_CHECK_ISSUER,
      requiredClaims: ["sub", "iat", "exp", "aud", "iss"],
    });
    return { tokenPresent: true, valid: true, enforced, code: "APP_CHECK_VALID" };
  } catch {
    if (enforced) throw new AuthenticationError("INVALID_APP_CHECK_TOKEN", 403);
    return { tokenPresent: true, valid: false, enforced, code: "APP_CHECK_INVALID" };
  }
}

function providerCategory(provider: string | undefined, emailVerified: boolean): VerifiedIdentity["provider"] {
  if (provider === "google.com") return "GOOGLE";
  if (provider === "custom" && emailVerified) return "EMAIL";
  if (provider) return "OTHER";
  return "UNKNOWN";
}

function emptyClaimChecks(): FirebaseClaimChecks {
  return {
    algorithmAllowed: false,
    keyResolved: false,
    issuerValid: false,
    audienceValid: false,
    subjectPresent: false,
    issuedAtValid: false,
    expiryValid: false,
    emailPresent: false,
    emailVerified: false,
  };
}

function inRange(value: number, minimum: number, maximum: number): boolean {
  return value >= minimum && value <= maximum;
}

function cleanClaim(value: unknown, maximumLength: number): string | undefined {
  if (typeof value !== "string") return undefined;
  const cleaned = value.trim().replace(/\s+/gu, " ");
  return cleaned && cleaned.length <= maximumLength ? cleaned : undefined;
}

function safeGooglePhoto(value: unknown): string | undefined {
  if (typeof value !== "string") return undefined;
  try {
    const url = new URL(value);
    return url.protocol === "https:" &&
      (url.hostname === "googleusercontent.com" || url.hostname.endsWith(".googleusercontent.com"))
      ? url.toString()
      : undefined;
  } catch {
    return undefined;
  }
}
