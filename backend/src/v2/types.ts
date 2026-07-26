export interface WorkerEnv {
  FIREBASE_PROJECT_ID?: string;
  PUBLIC_BASE_URL?: string;
  ALLOW_ANONYMOUS_AI_RECEIPT?: string;
  APP_CHECK_ENFORCED?: string;
  APP_CHECK_AUDIENCE?: string;
  APP_CHECK_ISSUER?: string;
  OPENAI_API_KEY?: string;
  OPENAI_RECEIPT_MODEL?: string;
  OPENAI_EXPENSE_MODEL?: string;
  RECEIPT_PARSE_AUDIT?: string;
  EXPENSES_DB?: unknown;
}

export interface VerifiedIdentity {
  principal: string;
  issuedAt: number;
  provider: "GOOGLE" | "OTHER" | "UNKNOWN";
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
