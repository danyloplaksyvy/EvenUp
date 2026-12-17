export interface WorkerEnv {
  FIREBASE_PROJECT_ID?: string;
  PUBLIC_BASE_URL?: string;
  ALLOW_ANONYMOUS_AI_RECEIPT?: string;
  APP_CHECK_ENFORCED?: string;
  APP_CHECK_AUDIENCE?: string;
  APP_CHECK_ISSUER?: string;
  OPENAI_API_KEY?: string;
  /** Open Exchange Rates app ID (Worker secret) for the daily rate refresh. */
  OPEN_EXCHANGE_RATES_APP_ID?: string;
  /** Secret key for contacts-discovery digests (Worker secret). */
  CONTACT_DISCOVERY_KEY?: string;
  CONTACT_MATCHES_PER_DAY?: string;
  OPENAI_RECEIPT_MODEL?: string;
  OPENAI_EXPENSE_MODEL?: string;
  RECEIPT_PARSE_AUDIT?: string;
  EXPENSES_DB?: unknown;
  ACCOUNT_FOUNDATION_ENABLED?: string;
  FRIENDS_ENABLED?: string;
  V2_EXPENSES_ENABLED?: string;
  ACTIVITY_ENABLED?: string;
  FRIEND_SAFETY_LIMIT?: string;
  FRIEND_SEARCHES_PER_MINUTE?: string;
  FRIEND_REQUESTS_PER_DAY?: string;
  FRIEND_INVITES_PER_DAY?: string;
  PUBLIC_WEB_BASE_URL?: string;
  ANDROID_APP_LINKS_PACKAGE_NAME?: string;
  ANDROID_APP_LINKS_SHA256_CERT_FINGERPRINTS?: string;
  HYPERDRIVE?: { connectionString?: string };
  PROFILE_AVATARS?: R2BucketLike;
  TERMS_VERSION?: string;
  PRIVACY_VERSION?: string;
  FIREBASE_SERVICE_ACCOUNT_EMAIL?: string;
  FIREBASE_SERVICE_ACCOUNT_PRIVATE_KEY?: string;
  /** Queue that wakes push delivery after a mutation (optional; inline when absent). */
  OUTBOX_QUEUE?: { send(message: unknown): Promise<void> };
  /** Test hook for FCM and OAuth calls. */
  FCM_FETCH?: typeof fetch;
}

export interface R2ObjectLike {
  body: ReadableStream;
  httpMetadata?: { contentType?: string };
}

export interface R2BucketLike {
  get(key: string): Promise<R2ObjectLike | null>;
  put(
    key: string,
    value: ArrayBuffer | ArrayBufferView | ReadableStream,
    options?: { httpMetadata?: { contentType?: string } },
  ): Promise<unknown>;
  delete(key: string): Promise<void>;
}

export interface VerifiedIdentity {
  principal: string;
  issuedAt: number;
  authenticatedAt: number;
  provider: "GOOGLE" | "OTHER" | "UNKNOWN";
  displayName?: string;
  photoUrl?: string;
  /** Verified email from the token, kept in memory only (contacts discovery). */
  verifiedEmail?: string;
  claimChecks: FirebaseClaimChecks;
}

export interface FirebaseClaimChecks {
  algorithmAllowed: boolean;
  keyResolved: boolean;
  issuerValid: boolean;
  audienceValid: boolean;
  subjectPresent: boolean;
  issuedAtValid: boolean;
  expiryValid: boolean;
  emailPresent: boolean;
  emailVerified: boolean;
}

export interface AppCheckVerification {
  tokenPresent: boolean;
  valid: boolean;
  enforced: boolean;
  code: "APP_CHECK_VALID" | "APP_CHECK_MISSING" | "APP_CHECK_INVALID" | "APP_CHECK_NOT_CONFIGURED";
}
