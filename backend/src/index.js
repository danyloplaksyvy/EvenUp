import { interpretExpense } from "./ai-expense.js";
import postgres from "postgres";

export default {
  async fetch(request, env) {
    return handleRequest(request, env);
  }
};

const SHARE_ID_ALPHABET = "0123456789ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz";
const SHARE_ID_LENGTH = 10;
const MAX_SHARE_ID_ATTEMPTS = 5;
const GUEST_ACCESS_COOKIE = "setry_guest_access";
const GUEST_ACCESS_TTL_SECONDS = 7 * 24 * 60 * 60;
const GUEST_ACCESS_MAX_FAILURES = 5;
const GUEST_ACCESS_LOCKOUT_MS = 10 * 60 * 1000;
// The SPLIT PAY wordmark (the app's setry_logo_inline_white vector), white on the green bar.
const SPLIT_PAY_WORDMARK_SVG =
  '<svg class="brand-logo" viewBox="0 0 361 52" fill="#ffffff" role="img" aria-label="Split Pay"><title>Split Pay</title><path d="M23.69,51.84C18.36,51.84 13.97,51.12 10.51,49.68C7.06,48.24 4.46,46.34 2.74,43.99C1.01,41.64 0.1,39.14 0,36.5C0,36.07 0.14,35.71 0.43,35.42C0.77,35.09 1.15,34.92 1.58,34.92H15.26C16.03,34.92 16.61,35.04 16.99,35.28C17.42,35.47 17.88,35.76 18.36,36.14C18.84,36.48 19.32,36.79 19.8,37.08C20.33,37.32 20.9,37.51 21.53,37.66C22.2,37.75 22.92,37.8 23.69,37.8C25.32,37.8 26.62,37.63 27.58,37.3C28.58,36.91 29.09,36.41 29.09,35.78C29.09,35.21 28.8,34.73 28.22,34.34C27.7,33.96 26.76,33.62 25.42,33.34C24.07,33 22.2,32.69 19.8,32.4C16.01,31.87 12.72,30.98 9.94,29.74C7.15,28.49 4.99,26.78 3.46,24.62C1.97,22.42 1.22,19.73 1.22,16.56C1.22,13.3 2.14,10.42 3.96,7.92C5.83,5.42 8.4,3.48 11.66,2.09C14.98,0.7 18.82,0 23.18,0C26.78,0 29.98,0.48 32.76,1.44C35.54,2.35 37.9,3.58 39.82,5.11C41.74,6.6 43.2,8.21 44.21,9.94C45.22,11.66 45.74,13.32 45.79,14.9C45.79,15.34 45.62,15.72 45.29,16.06C45,16.34 44.66,16.49 44.28,16.49H29.88C29.21,16.49 28.66,16.39 28.22,16.2C27.84,16.01 27.43,15.72 27,15.34C26.76,15.1 26.3,14.83 25.63,14.54C25.01,14.21 24.19,14.04 23.18,14.04C21.98,14.04 21.1,14.23 20.52,14.62C19.99,14.95 19.73,15.43 19.73,16.06C19.73,16.49 19.94,16.9 20.38,17.28C20.81,17.66 21.6,18 22.75,18.29C23.9,18.58 25.56,18.86 27.72,19.15C32.52,19.73 36.36,20.66 39.24,21.96C42.17,23.21 44.28,24.89 45.58,27C46.92,29.11 47.59,31.73 47.59,34.85C47.59,38.35 46.54,41.38 44.42,43.92C42.36,46.46 39.53,48.43 35.93,49.82C32.33,51.17 28.25,51.84 23.69,51.84Z"/><path d="M52.65,51.12C52.12,51.12 51.67,50.93 51.28,50.54C50.9,50.16 50.71,49.7 50.71,49.18V2.66C50.71,2.14 50.9,1.68 51.28,1.3C51.67,0.91 52.12,0.72 52.65,0.72H74.47C78.84,0.72 82.63,1.37 85.84,2.66C89.11,3.91 91.63,5.86 93.4,8.5C95.23,11.09 96.14,14.38 96.14,18.36C96.14,22.34 95.23,25.61 93.4,28.15C91.63,30.65 89.11,32.5 85.84,33.7C82.63,34.85 78.84,35.42 74.47,35.42H69.43V49.18C69.43,49.7 69.24,50.16 68.85,50.54C68.47,50.93 68.01,51.12 67.48,51.12H52.65ZM69.07,22.1H74.11C74.88,22.1 75.62,21.82 76.34,21.24C77.06,20.62 77.42,19.61 77.42,18.22C77.42,17.3 77.18,16.39 76.7,15.48C76.27,14.57 75.4,14.11 74.11,14.11H69.07V22.1Z"/><path d="M101.26,51.12C100.73,51.12 100.27,50.93 99.89,50.54C99.5,50.16 99.31,49.7 99.31,49.18V2.66C99.31,2.14 99.5,1.68 99.89,1.3C100.27,0.91 100.73,0.72 101.26,0.72H115.66C116.18,0.72 116.64,0.91 117.03,1.3C117.41,1.68 117.6,2.14 117.6,2.66V36.36H137.54C138.07,36.36 138.53,36.55 138.91,36.94C139.3,37.32 139.49,37.78 139.49,38.3V49.18C139.49,49.7 139.3,50.16 138.91,50.54C138.53,50.93 138.07,51.12 137.54,51.12H101.26Z"/><path d="M144.17,51.12C143.64,51.12 143.18,50.93 142.8,50.54C142.41,50.16 142.22,49.7 142.22,49.18V2.66C142.22,2.14 142.41,1.68 142.8,1.3C143.18,0.91 143.64,0.72 144.17,0.72H158.85C159.38,0.72 159.84,0.91 160.22,1.3C160.61,1.68 160.8,2.14 160.8,2.66V49.18C160.8,49.7 160.61,50.16 160.22,50.54C159.84,50.93 159.38,51.12 158.85,51.12H144.17Z"/><path d="M179.68,51.12C179.15,51.12 178.69,50.93 178.31,50.54C177.92,50.16 177.73,49.7 177.73,49.18V16.2H165.78C165.25,16.2 164.79,16.01 164.41,15.62C164.03,15.24 163.84,14.78 163.84,14.26V2.66C163.84,2.14 164.03,1.68 164.41,1.3C164.79,0.91 165.25,0.72 165.78,0.72H207.97C208.5,0.72 208.96,0.91 209.34,1.3C209.72,1.68 209.91,2.14 209.91,2.66V14.26C209.91,14.78 209.72,15.24 209.34,15.62C208.96,16.01 208.5,16.2 207.97,16.2H196.02V49.18C196.02,49.7 195.83,50.16 195.44,50.54C195.06,50.93 194.6,51.12 194.07,51.12H179.68Z"/><path d="M224.52,51.12C223.99,51.12 223.54,50.93 223.15,50.54C222.77,50.16 222.58,49.7 222.58,49.18V2.66C222.58,2.14 222.77,1.68 223.15,1.3C223.54,0.91 223.99,0.72 224.52,0.72H246.34C250.71,0.72 254.5,1.37 257.71,2.66C260.98,3.91 263.5,5.86 265.27,8.5C267.1,11.09 268.01,14.38 268.01,18.36C268.01,22.34 267.1,25.61 265.27,28.15C263.5,30.65 260.98,32.5 257.71,33.7C254.5,34.85 250.71,35.42 246.34,35.42H241.3V49.18C241.3,49.7 241.11,50.16 240.72,50.54C240.34,50.93 239.88,51.12 239.35,51.12H224.52ZM240.94,22.1H245.98C246.75,22.1 247.49,21.82 248.21,21.24C248.93,20.62 249.29,19.61 249.29,18.22C249.29,17.3 249.05,16.39 248.57,15.48C248.14,14.57 247.27,14.11 245.98,14.11H240.94V22.1Z"/><path d="M264.87,51.12C264.44,51.12 264.05,50.98 263.72,50.69C263.43,50.35 263.29,49.97 263.29,49.54C263.29,49.34 263.31,49.18 263.36,49.03L279.42,3.1C279.56,2.57 279.89,2.04 280.42,1.51C280.95,0.98 281.7,0.72 282.65,0.72H298.28C299.24,0.72 299.98,0.98 300.51,1.51C301.04,2.04 301.38,2.57 301.52,3.1L317.58,49.03C317.62,49.18 317.65,49.34 317.65,49.54C317.65,49.97 317.48,50.35 317.14,50.69C316.86,50.98 316.49,51.12 316.06,51.12H302.74C301.83,51.12 301.16,50.93 300.73,50.54C300.34,50.11 300.08,49.7 299.93,49.32L298.21,44.57H282.73L281,49.32C280.86,49.7 280.59,50.11 280.21,50.54C279.82,50.93 279.15,51.12 278.19,51.12H264.87ZM286.4,30.53H294.54L290.43,17.14L286.4,30.53Z"/><path d="M327.65,51.12C327.13,51.12 326.67,50.93 326.29,50.54C325.9,50.16 325.71,49.7 325.71,49.18V34.99L309.51,2.95C309.46,2.86 309.42,2.76 309.37,2.66C309.37,2.52 309.37,2.4 309.37,2.3C309.37,1.87 309.51,1.51 309.8,1.22C310.14,0.89 310.52,0.72 310.95,0.72H324.49C325.45,0.72 326.17,0.96 326.65,1.44C327.13,1.92 327.42,2.28 327.51,2.52L334.71,16.99L341.91,2.52C342.01,2.28 342.3,1.92 342.77,1.44C343.26,0.96 343.98,0.72 344.93,0.72H358.47C358.9,0.72 359.26,0.89 359.55,1.22C359.89,1.51 360.05,1.87 360.05,2.3C360.05,2.4 360.03,2.52 359.98,2.66C359.98,2.76 359.96,2.86 359.91,2.95L343.71,34.99V49.18C343.71,49.7 343.52,50.16 343.14,50.54C342.75,50.93 342.3,51.12 341.77,51.12H327.65Z"/></svg>';
const OPENAI_RESPONSES_URL = "https://api.openai.com/v1/responses";
const DEFAULT_RECEIPT_OPENAI_TIMEOUT_MILLIS = 60_000;
const DEFAULT_OPENAI_MODEL = "gpt-4.1-mini";
const MAX_RECEIPT_IMAGE_BYTES = 7 * 1024 * 1024;
const SUPPORTED_RECEIPT_IMAGE_MIME_TYPES = new Set([
  "image/jpeg",
  "image/jpg",
  "image/png",
  "image/webp",
  "image/gif"
]);
const VISUALLY_SIMILAR_DIGITS = {
  "0": ["6", "8"],
  "3": ["8"],
  "5": ["6"],
  "6": ["0", "5", "8"],
  "8": ["0", "3", "6", "9"],
  "9": ["8"]
};
const RECEIPT_PARSE_ERROR = {
  error: {
    code: "RECEIPT_PARSE_FAILED",
    message: "Could not read this receipt. Please try again or enter it manually."
  }
};
const RECEIPT_IMAGE_UNSUPPORTED_ERROR = {
  error: {
    code: "RECEIPT_IMAGE_UNSUPPORTED",
    message: "Unsupported receipt image format. Please choose a JPEG, PNG, WEBP, or non-animated GIF image."
  }
};
const RECEIPT_IMAGE_TOO_LARGE_ERROR = {
  error: {
    code: "RECEIPT_IMAGE_TOO_LARGE",
    message: "Receipt image is too large. Please choose a smaller image."
  }
};
const MONTH_LABELS = ["Jan", "Feb", "Mar", "Apr", "May", "Jun", "Jul", "Aug", "Sep", "Oct", "Nov", "Dec"];

const receiptResponseSchema = {
  type: "object",
  additionalProperties: false,
  required: [
    "merchantName",
    "transactionDate",
    "currency",
    "items",
    "fees",
    "subtotalMinor",
    "totalMinor",
    "confidence",
    "corrections",
    "reviewWarnings"
  ],
  properties: {
    merchantName: { type: "string" },
    transactionDate: { type: ["string", "null"] },
    currency: { type: "string" },
    items: {
      type: "array",
      items: {
        type: "object",
        additionalProperties: false,
        required: [
          "name",
          "quantity",
          "unitPriceMinor",
          "totalPriceMinor",
          "confidence",
          "candidatesMinor",
          "needsReview"
        ],
        properties: {
          name: { type: "string" },
          quantity: { type: "number" },
          unitPriceMinor: { type: "integer" },
          totalPriceMinor: { type: "integer" },
          confidence: { type: "number" },
          candidatesMinor: {
            type: "array",
            items: { type: "integer" }
          },
          needsReview: { type: "boolean" }
        }
      }
    },
    fees: {
      type: "array",
      items: {
        type: "object",
        additionalProperties: false,
        required: ["type", "label", "amountMinor"],
        properties: {
          type: {
            type: "string",
            enum: ["TAX", "TIP", "SERVICE_FEE", "DISCOUNT", "OTHER"]
          },
          label: { type: "string" },
          amountMinor: { type: "integer" }
        }
      }
    },
    subtotalMinor: { type: "integer" },
    totalMinor: { type: "integer" },
    confidence: { type: "number" },
    corrections: {
      type: "array",
      items: {
        type: "object",
        additionalProperties: false,
        required: ["field", "itemName", "fromMinor", "toMinor", "reason"],
        properties: {
          field: { type: "string" },
          itemName: { type: ["string", "null"] },
          fromMinor: { type: "integer" },
          toMinor: { type: "integer" },
          reason: { type: "string" }
        }
      }
    },
    reviewWarnings: {
      type: "array",
      items: { type: "string" }
    }
  }
};

export async function handleRequest(request, env = {}) {
  const url = new URL(request.url);

  if (url.pathname === "/health") {
    return methodGuard(request, "GET", () => jsonResponse({ ok: true }));
  }

  if (url.pathname === "/v1/expenses") {
    return methodGuard(request, "POST", () => saveExpense(request, env));
  }

  if (url.pathname === "/v1/expenses/interpret") {
    return methodGuard(request, "POST", () => interpretExpense(request, env));
  }

  if (url.pathname.startsWith("/v1/expenses/")) {
    return methodGuard(request, "GET", () => {
      const shareId = decodeURIComponent(url.pathname.slice("/v1/expenses/".length));
      return fetchExpenseResponse(shareId, request, env);
    });
  }

  if (url.pathname === "/v1/receipts/parse") {
    return methodGuard(request, "POST", () => parseReceipt(request, env));
  }

  if (url.pathname.startsWith("/e/")) {
    const pathRemainder = url.pathname.slice("/e/".length);
    const isAccessPost = pathRemainder.endsWith("/access");
    const shareIdSegment = isAccessPost ? pathRemainder.slice(0, -"/access".length) : pathRemainder;
    const shareId = decodeURIComponent(shareIdSegment);

    if (isAccessPost) {
      return methodGuard(request, "POST", () => verifyGuestAccessResponse(shareId, request, env));
    }

    if (request.method !== "GET") {
      return htmlResponse(renderGuestErrorPage("Link unavailable", "This link cannot be opened."), 405);
    }

    return renderGuestExpenseResponse(shareId, request, env);
  }

  return jsonResponse(
    {
      error: {
        code: "NOT_FOUND",
        message: "Route not found."
      }
    },
    404
  );
}

async function methodGuard(request, method, handler) {
  if (request.method !== method) {
    return jsonResponse(
      {
        error: {
          code: "METHOD_NOT_ALLOWED",
          message: "Method not allowed."
        }
      },
      405,
      {
        Allow: method
      }
    );
  }

  return handler();
}

async function saveExpense(request, env) {
  if (!env.EXPENSES_DB) {
    return jsonResponse(
      {
        error: {
          code: "SERVER_MISCONFIGURED",
          message: "Expense storage is not configured."
        }
      },
      500
    );
  }

  let payload;
  try {
    payload = await request.json();
  } catch {
    return validationError("Request body must be valid JSON.");
  }

  const validationMessage = validateExpensePayload(payload);
  if (validationMessage) {
    return validationError(validationMessage);
  }

  const guestPasscode = normalizeGuestPasscode(payload.guestAccess?.passcode);
  const passcodeMaterial = guestPasscode ? await createGuestPasscodeMaterial(guestPasscode) : null;
  const storedPayload = stripGuestAccess(payload);
  const expenseId = `expense_${crypto.randomUUID()}`;
  const createdAt = new Date().toISOString();
  const publicBaseUrl = env.PUBLIC_BASE_URL || new URL(request.url).origin;

  for (let attempt = 0; attempt < MAX_SHARE_ID_ATTEMPTS; attempt += 1) {
    const shareId = generateShareId();

    try {
      await env.EXPENSES_DB
        .prepare(
          [
            "INSERT INTO expenses",
            "(id, share_id, title, payload_json, guest_passcode_hash, guest_passcode_salt, created_at)",
            "VALUES (?, ?, ?, ?, ?, ?, ?)"
          ].join(" ")
        )
        .bind(
          expenseId,
          shareId,
          payload.title.trim(),
          JSON.stringify(storedPayload),
          passcodeMaterial?.hash ?? null,
          passcodeMaterial?.salt ?? null,
          createdAt
        )
        .run();

      return jsonResponse(
        {
          expenseId,
          shareId,
          shareUrl: new URL(`/e/${shareId}`, publicBaseUrl).toString()
        },
        201
      );
    } catch (error) {
      if (!isUniqueConstraintError(error) || attempt === MAX_SHARE_ID_ATTEMPTS - 1) {
        return jsonResponse(
          {
            error: {
              code: "EXPENSE_SAVE_FAILED",
              message: "Could not save this expense. Please try again."
            }
          },
          500
        );
      }
    }
  }

  return jsonResponse(
    {
      error: {
        code: "EXPENSE_SAVE_FAILED",
        message: "Could not save this expense. Please try again."
      }
    },
    500
  );
}

async function fetchExpenseResponse(shareId, request, env) {
  const row = await findExpenseByShareId(shareId, env);
  if (!row) {
    return jsonResponse(
      {
        error: {
          code: "EXPENSE_NOT_FOUND",
          message: "Expense not found."
        }
      },
      404
    );
  }

  if (isPasscodeProtected(row) && !(await hasGuestAccess(row, request, env))) {
    return jsonResponse(
      {
        error: {
          code: "GUEST_ACCESS_REQUIRED",
          message: "Enter the guest passcode to view this expense."
        }
      },
      401
    );
  }

  return jsonResponse(expenseApiResponse(row));
}

export async function findExpenseByShareId(shareId, env) {
  if (!isValidShareId(shareId)) {
    return null;
  }

  if (env.HYPERDRIVE?.connectionString) {
    const sql = postgres(env.HYPERDRIVE.connectionString, { prepare: false, max: 1 });
    try {
      const [row] = await sql`
        SELECT legacy_expense_id AS id, share_id, title, payload,
               guest_passcode_hash, guest_passcode_salt, created_at
        FROM account_expenses
        WHERE share_id = ${shareId} AND state = 'ACTIVE'
        LIMIT 1
      `;
      if (row) {
        return {
          ...row,
          payload_json: typeof row.payload === "string" ? row.payload : JSON.stringify(row.payload),
          created_at: new Date(row.created_at).toISOString()
        };
      }
    } catch {
      // A PostgreSQL outage must not make anonymous D1 shares unreadable.
    } finally {
      await sql.end();
    }
  }

  if (!env.EXPENSES_DB) return null;

  return env.EXPENSES_DB
    .prepare(
      [
        "SELECT id, share_id, title, payload_json,",
        "guest_passcode_hash, guest_passcode_salt, created_at",
        "FROM expenses WHERE share_id = ?"
      ].join(" ")
    )
    .bind(shareId)
    .first();
}

function expenseApiResponse(row) {
  const payload = JSON.parse(row.payload_json);
  return {
    ...payload,
    expenseId: row.id,
    shareId: row.share_id,
    title: payload.title || row.title,
    createdAt: row.created_at
  };
}

export function validateExpensePayload(payload) {
  if (!payload || typeof payload !== "object" || Array.isArray(payload)) {
    return "Request body must be a finalized expense object.";
  }

  if (payload.schemaVersion !== 1 && payload.schemaVersion !== 2) {
    return "schemaVersion must be 1 or 2.";
  }

  if (typeof payload.title !== "string" || payload.title.trim().length === 0) {
    return "title is required.";
  }

  if (!payload.receipt || typeof payload.receipt !== "object" || Array.isArray(payload.receipt)) {
    return "receipt is required.";
  }

  if (!Array.isArray(payload.participants)) {
    return "participants must be an array.";
  }

  const participantIds = new Set(
    payload.participants
      .filter((participant) => participant && typeof participant.id === "string" && participant.id.trim())
      .map((participant) => participant.id)
  );
  if (participantIds.size !== payload.participants.length) {
    return "participants must have unique non-empty ids.";
  }

  if (
    typeof payload.payerParticipantId !== "string" ||
    payload.payerParticipantId.trim().length === 0
  ) {
    return "payerParticipantId is required.";
  }

  if (!participantIds.has(payload.payerParticipantId)) {
    return "payerParticipantId must identify a participant.";
  }

  if (!Array.isArray(payload.itemAssignments)) {
    return "itemAssignments must be an array.";
  }

  if (!Array.isArray(payload.feeAllocations)) {
    return "feeAllocations must be an array.";
  }

  if (!payload.summary || typeof payload.summary !== "object" || Array.isArray(payload.summary)) {
    return "summary is required.";
  }

  if (payload.schemaVersion === 2) {
    const totalOnlyValidation = validateTotalOnlyExpensePayload(payload, participantIds);
    if (totalOnlyValidation) return totalOnlyValidation;
  }

  if (payload.guestAccess !== undefined) {
    if (!payload.guestAccess || typeof payload.guestAccess !== "object" || Array.isArray(payload.guestAccess)) {
      return "guestAccess must be an object.";
    }

    if (!normalizeGuestPasscode(payload.guestAccess.passcode)) {
      return "guestAccess.passcode must be exactly four letters.";
    }
  }

  return null;
}

function validateTotalOnlyExpensePayload(payload, participantIds) {
  const receipt = payload.receipt;
  if (receipt.pricingMode !== "TOTAL_ONLY") return "schemaVersion 2 requires receipt.pricingMode TOTAL_ONLY.";
  if (participantIds.size < 2) return "schemaVersion 2 requires at least two participants.";
  if (!Number.isInteger(receipt.totalMinor) || receipt.totalMinor <= 0) return "receipt.totalMinor must be positive.";
  if (!Array.isArray(receipt.items) || receipt.items.length !== 0) return "Total-only expenses cannot contain priced items.";
  if (!Array.isArray(payload.itemAssignments) || payload.itemAssignments.length !== 0) {
    return "Total-only expenses cannot contain item assignments.";
  }
  if (receipt.descriptiveItems !== undefined && receipt.descriptiveItems !== null) {
    if (!Array.isArray(receipt.descriptiveItems)) return "receipt.descriptiveItems must be an array.";
    if (receipt.descriptiveItems.some((item) => !item || typeof item.name !== "string" || !item.name.trim())) {
      return "Descriptive items must have non-empty names.";
    }
  }
  if (!Array.isArray(receipt.fees) || receipt.fees.some((fee) => !Number.isInteger(fee?.amountMinor))) {
    return "receipt.fees must use integer minor units.";
  }

  const feeTotal = receipt.fees.reduce((sum, fee) => sum + fee.amountMinor, 0);
  const expectedBase = receipt.totalMinor - feeTotal;
  if (expectedBase < 0) return "Total-only base amount cannot be negative.";
  const allocation = payload.baseAllocation;
  if (!allocation || allocation.mode !== "EQUAL" || !Array.isArray(allocation.shares)) {
    return "schemaVersion 2 requires an equal baseAllocation.";
  }
  const shareParticipants = new Set(allocation.shares.map((share) => share?.participantId));
  if (
    allocation.shares.length !== participantIds.size ||
    shareParticipants.size !== participantIds.size ||
    Array.from(participantIds).some((participantId) => !shareParticipants.has(participantId))
  ) {
    return "baseAllocation must include every participant exactly once.";
  }
  if (allocation.shares.some((share) => !Number.isInteger(share?.amountMinor) || share.amountMinor < 0)) {
    return "baseAllocation shares must use non-negative integer minor units.";
  }
  const amounts = allocation.shares.map((share) => share.amountMinor);
  if (amounts.reduce((sum, amount) => sum + amount, 0) !== expectedBase) {
    return "baseAllocation shares must sum to total minus fees and discounts.";
  }
  if (amounts.length && Math.max(...amounts) - Math.min(...amounts) > 1) {
    return "baseAllocation shares must be equal with deterministic remainder cents.";
  }
  return null;
}

export function stripGuestAccess(payload) {
  const { guestAccess, ...storedPayload } = payload;
  return storedPayload;
}

function validationError(message) {
  return jsonResponse(
    {
      error: {
        code: "INVALID_EXPENSE_PAYLOAD",
        message
      }
    },
    400
  );
}

export function generateShareId() {
  const randomBytes = new Uint8Array(SHARE_ID_LENGTH);
  crypto.getRandomValues(randomBytes);

  return Array.from(randomBytes, (byte) => SHARE_ID_ALPHABET[byte % SHARE_ID_ALPHABET.length]).join(
    ""
  );
}

function isUniqueConstraintError(error) {
  const message = String(error?.message || error || "").toLowerCase();
  return message.includes("unique") || message.includes("constraint");
}

async function parseReceipt(request, env) {
  const requestId = receiptParseRequestId(request);
  const totalStart = Date.now();

  if (!env.OPENAI_API_KEY) {
    return receiptParseJsonResponse(
      env,
      requestId,
      {
        error: {
          code: "SERVER_MISCONFIGURED",
          message: "Receipt parsing is not configured."
        }
      },
      500,
      totalStart,
      { result: "server_misconfigured" }
    );
  }

  let payload;
  const requestJsonStart = Date.now();
  try {
    payload = await request.json();
  } catch {
    logReceiptParseTiming(env, requestId, "request_json", requestJsonStart, {
      result: "invalid_json"
    }, true);
    return receiptParseJsonResponse(env, requestId, RECEIPT_PARSE_ERROR, 400, totalStart, {
      result: "invalid_json"
    });
  }
  logReceiptParseTiming(env, requestId, "request_json", requestJsonStart, {
    result: "parsed"
  });

  const validationStart = Date.now();
  const validationFailure = receiptParseRequestValidationFailure(payload);
  if (validationFailure) {
    logReceiptParseTiming(env, requestId, "request_validation", validationStart, {
      ...receiptParseRequestMetadata(payload),
      valid: false,
      reason: validationFailure.result
    }, true);
    return receiptParseJsonResponse(env, requestId, validationFailure.body, validationFailure.status, totalStart, {
      result: validationFailure.result
    });
  }
  logReceiptParseTiming(env, requestId, "request_validation", validationStart, {
    ...receiptParseRequestMetadata(payload),
    valid: true
  });

  try {
    const fetcher = env.OPENAI_FETCH || fetch;
    const firstOpenAiStart = Date.now();
    const response = await fetcher(OPENAI_RESPONSES_URL, {
      method: "POST",
      headers: {
        Authorization: `Bearer ${env.OPENAI_API_KEY}`,
        "Content-Type": "application/json"
      },
      body: JSON.stringify(openAiReceiptRequest(payload, env)),
      signal: AbortSignal.timeout(receiptOpenAiTimeout(env))
    });
    logReceiptParseTiming(env, requestId, "openai_first_request", firstOpenAiStart, {
      status: response.status,
      ok: response.ok
    }, !response.ok);

    const firstResponseJsonStart = Date.now();
    const responseJson = await response.json();
    logReceiptParseTiming(env, requestId, "openai_first_response_json", firstResponseJsonStart, {
      status: response.status,
      ok: response.ok
    }, !response.ok);
    if (!response.ok) {
      return receiptParseJsonResponse(env, requestId, RECEIPT_PARSE_ERROR, 502, totalStart, {
        result: "openai_error",
        auditInvoked: false
      });
    }

    const normalizeStart = Date.now();
    const outputText = extractOpenAiOutputText(responseJson);
    if (!outputText) {
      logReceiptParseTiming(env, requestId, "first_response_normalize", normalizeStart, {
        valid: false,
        reason: "missing_output_text"
      }, true);
      return receiptParseJsonResponse(env, requestId, RECEIPT_PARSE_ERROR, 502, totalStart, {
        result: "missing_output_text",
        auditInvoked: false
      });
    }

    const receipt = normalizeParsedReceipt(JSON.parse(outputText));
    if (!isValidParsedReceipt(receipt)) {
      logReceiptParseTiming(env, requestId, "first_response_normalize", normalizeStart, {
        ...receiptSummaryMetadata(receipt),
        valid: false
      }, true);
      return receiptParseJsonResponse(env, requestId, RECEIPT_PARSE_ERROR, 502, totalStart, {
        result: "invalid_receipt",
        auditInvoked: false
      });
    }
    logReceiptParseTiming(env, requestId, "first_response_normalize", normalizeStart, {
      ...receiptSummaryMetadata(receipt),
      valid: true
    });

    const reconciliationStart = Date.now();
    const reconciledReceipt = reconcileReceiptSubtotal(receipt);
    const isReconciled = isReceiptSubtotalReconciled(reconciledReceipt);
    const auditEnabled = isReceiptParseAuditEnabled(env);
    const domainValidation = validateAndroidCompatibleReceipt(reconciledReceipt);
    logReceiptParseTiming(env, requestId, "receipt_domain_validation", reconciliationStart, {
      ...receiptSummaryMetadata(reconciledReceipt),
      ...domainValidationLogMetadata(domainValidation),
      phase: "first"
    }, !domainValidation.valid);
    const auditEligible = !isReconciled || !domainValidation.valid;
    const auditInvoked = auditEligible && auditEnabled;
    logReceiptParseTiming(env, requestId, "deterministic_reconciliation", reconciliationStart, {
      ...receiptSummaryMetadata(reconciledReceipt),
      auditEligible,
      auditEnabled,
      auditInvoked,
      reconciled: isReconciled
    });
    if (!auditInvoked) {
      if (!domainValidation.valid) {
        return receiptParseJsonResponse(env, requestId, RECEIPT_PARSE_ERROR, 502, totalStart, {
          result: "invalid_receipt_domain",
          auditInvoked,
          ...domainValidationErrorMetadata(domainValidation),
          ...receiptSummaryMetadata(reconciledReceipt)
        });
      }
      return receiptParseJsonResponse(env, requestId, reconciledReceipt, 200, totalStart, {
        result: "success",
        auditInvoked,
        ...receiptSummaryMetadata(reconciledReceipt)
      });
    }

    const auditedReceipt = await auditReceiptIfNeeded(payload, reconciledReceipt, env, fetcher, requestId);
    const auditedDomainValidation = validateAndroidCompatibleReceipt(auditedReceipt);
    logReceiptParseTiming(env, requestId, "receipt_domain_validation", Date.now(), {
      ...receiptSummaryMetadata(auditedReceipt),
      ...domainValidationLogMetadata(auditedDomainValidation),
      phase: "audit"
    }, !auditedDomainValidation.valid);
    if (!auditedDomainValidation.valid) {
      return receiptParseJsonResponse(env, requestId, RECEIPT_PARSE_ERROR, 502, totalStart, {
        result: "invalid_receipt_domain",
        auditInvoked: true,
        ...domainValidationErrorMetadata(auditedDomainValidation),
        ...receiptSummaryMetadata(auditedReceipt)
      });
    }
    return receiptParseJsonResponse(env, requestId, auditedReceipt, 200, totalStart, {
      result: "success",
      auditInvoked: true,
      ...receiptSummaryMetadata(auditedReceipt)
    });
  } catch (error) {
    logReceiptParseTiming(env, requestId, "parse_exception", totalStart, {
      errorType: error?.name || "Error"
    }, true);
    return receiptParseJsonResponse(env, requestId, RECEIPT_PARSE_ERROR, 502, totalStart, {
      result: "exception"
    });
  }
}

function isReceiptParseAuditEnabled(env) {
  return env.RECEIPT_PARSE_AUDIT === true || env.RECEIPT_PARSE_AUDIT === "true";
}

function receiptParseRequestId(request) {
  const headerValue = request.headers.get("X-Setry-Request-Id");
  if (typeof headerValue === "string" && /^[0-9A-Za-z._:-]{1,96}$/.test(headerValue)) {
    return headerValue;
  }

  return `receipt-worker-${crypto.randomUUID()}`;
}

function receiptParseRequestMetadata(payload) {
  const imageBase64 = typeof payload?.imageBase64 === "string" ? payload.imageBase64 : "";
  const mimeType = typeof payload?.mimeType === "string" ? payload.mimeType : "unknown";
  return {
    imageBytes: imageBase64 ? estimateBase64ByteLength(imageBase64) : 0,
    base64Length: imageBase64.length,
    mimeType
  };
}

function receiptSummaryMetadata(receipt) {
  return {
    itemCount: Array.isArray(receipt?.items) ? receipt.items.length : 0,
    feeCount: Array.isArray(receipt?.fees) ? receipt.fees.length : 0,
    warningCount: Array.isArray(receipt?.reviewWarnings) ? receipt.reviewWarnings.length : 0
  };
}

function domainValidationLogMetadata(validation) {
  if (validation.valid) {
    return { valid: true };
  }

  return {
    valid: false,
    reason: validation.reason,
    fieldPath: validation.fieldPath
  };
}

function domainValidationErrorMetadata(validation) {
  if (validation.valid) return {};

  return {
    reason: validation.reason,
    fieldPath: validation.fieldPath
  };
}

function receiptParseJsonResponse(env, requestId, body, status, totalStart, metadata = {}) {
  const responseStart = Date.now();
  const response = jsonResponse(body, status);
  logReceiptParseTiming(env, requestId, "final_response", responseStart, {
    status,
    ...metadata
  }, status >= 400);
  logReceiptParseTiming(env, requestId, "parse_total", totalStart, {
    status,
    ...metadata
  }, status >= 400);
  return response;
}

function logReceiptParseTiming(env, requestId, stage, startMs, metadata = {}, warning = false) {
  const event = {
    type: "receipt_parse_timing",
    requestId,
    stage,
    durationMs: Math.max(0, Date.now() - startMs),
    ...metadata
  };

  const logger = env.RECEIPT_PARSE_LOGGER;
  if (logger && typeof logger.log === "function") {
    logger.log(event);
    return;
  }

  const message = JSON.stringify(event);
  if (warning) {
    console.warn(message);
  } else {
    console.log(message);
  }
}

function receiptParseRequestValidationFailure(payload) {
  if (!payload || typeof payload !== "object" || Array.isArray(payload)) {
    return {
      body: RECEIPT_PARSE_ERROR,
      status: 400,
      result: "invalid_request"
    };
  }

  if (typeof payload.imageBase64 !== "string" || payload.imageBase64.trim().length === 0) {
    return {
      body: RECEIPT_PARSE_ERROR,
      status: 400,
      result: "invalid_request"
    };
  }

  const mimeType = normalizedReceiptImageMimeType(payload.mimeType);
  if (!mimeType || !SUPPORTED_RECEIPT_IMAGE_MIME_TYPES.has(mimeType)) {
    return {
      body: RECEIPT_IMAGE_UNSUPPORTED_ERROR,
      status: 400,
      result: "unsupported_image_type"
    };
  }

  if (estimateBase64ByteLength(payload.imageBase64) > MAX_RECEIPT_IMAGE_BYTES) {
    return {
      body: RECEIPT_IMAGE_TOO_LARGE_ERROR,
      status: 413,
      result: "image_too_large"
    };
  }

  if (mimeType === "image/gif" && isAnimatedGif(payload.imageBase64)) {
    return {
      body: RECEIPT_IMAGE_UNSUPPORTED_ERROR,
      status: 400,
      result: "unsupported_animated_gif"
    };
  }

  return null;
}

function normalizedReceiptImageMimeType(value) {
  if (typeof value !== "string") return null;
  const mimeType = value.split(";")[0].trim().toLowerCase();
  if (mimeType === "image/jpg") return "image/jpeg";
  return mimeType;
}

function isAnimatedGif(imageBase64) {
  let binary;
  try {
    binary = atob(imageBase64.replace(/\s/g, ""));
  } catch {
    return false;
  }

  if (!binary.startsWith("GIF87a") && !binary.startsWith("GIF89a")) return false;
  if (binary.length < 13) return false;

  const byteAt = (index) => binary.charCodeAt(index) & 0xff;
  const packed = byteAt(10);
  let index = 13;
  if ((packed & 0x80) !== 0) {
    index += 3 * (2 ** ((packed & 0x07) + 1));
  }

  let imageDescriptorCount = 0;
  while (index < binary.length) {
    const blockType = byteAt(index);
    index += 1;

    if (blockType === 0x3b) return false;

    if (blockType === 0x21) {
      index += 1;
      index = skipGifSubBlocks(binary, index);
      continue;
    }

    if (blockType !== 0x2c) return false;

    imageDescriptorCount += 1;
    if (imageDescriptorCount > 1) return true;

    if (index + 9 > binary.length) return false;
    const imagePacked = byteAt(index + 8);
    index += 9;
    if ((imagePacked & 0x80) !== 0) {
      index += 3 * (2 ** ((imagePacked & 0x07) + 1));
    }
    index += 1;
    index = skipGifSubBlocks(binary, index);
  }

  return false;
}

function skipGifSubBlocks(binary, index) {
  while (index < binary.length) {
    const blockSize = binary.charCodeAt(index) & 0xff;
    index += 1;
    if (blockSize === 0) return index;
    index += blockSize;
  }

  return index;
}

function estimateBase64ByteLength(value) {
  const normalized = value.replace(/\s/g, "");
  const padding = normalized.endsWith("==") ? 2 : normalized.endsWith("=") ? 1 : 0;
  return Math.floor((normalized.length * 3) / 4) - padding;
}

function openAiReceiptRequest(payload, env) {
  const currencyHint = typeof payload.currencyHint === "string" ? payload.currencyHint : "unknown";
  const localeHint = typeof payload.localeHint === "string" ? payload.localeHint : "unknown";

  return {
    model: env.OPENAI_MODEL || DEFAULT_OPENAI_MODEL,
    input: [
      {
        role: "system",
        content: [
          {
            type: "input_text",
            text: [
              "You are a receipt parsing engine for a shared expense app.",
              "Return strict JSON only through the requested schema.",
              "Use integer minor units for every money field.",
              "Preserve visible receipt item order.",
              "Use null for transactionDate if no date is visible.",
              "Use fee type DISCOUNT for discounts and keep discount amountMinor negative.",
              "Do not return VAT, IVA, GST, or tax summary rows as fees when they are already included in the printed total.",
              "Only return true extra charges as additive fees. If a tax summary row shows both tax amount and gross total, never use the gross or receipt total as the tax amount.",
              "Do not invent items or prices.",
              "unitPriceMinor is the per-unit price. totalPriceMinor is the printed line total for that item.",
              "For quantity greater than 1, totalPriceMinor must be the line total, usually quantity times unitPriceMinor. Do not copy the unit price into totalPriceMinor when a separate line total is visible.",
              "For each item, return candidatesMinor with the parsed totalPriceMinor first and any visually plausible alternatives after it.",
              "Set item confidence between 0 and 1 and needsReview true for ambiguous item prices.",
              "Return empty corrections and reviewWarnings arrays in the first extraction pass."
            ].join(" ")
          }
        ]
      },
      {
        role: "user",
        content: [
          {
            type: "input_text",
            text: `Parse this receipt. Locale hint: ${localeHint}. Currency hint: ${currencyHint}.`
          },
          {
            type: "input_image",
            image_url: `data:${normalizedReceiptImageMimeType(payload.mimeType)};base64,${payload.imageBase64}`,
            detail: "high"
          }
        ]
      }
    ],
    text: {
      format: {
        type: "json_schema",
        name: "receipt_parse",
        strict: true,
        schema: receiptResponseSchema
      }
    }
  };
}

function openAiReceiptAuditRequest(payload, extractedReceipt, env) {
  const currencyHint = typeof payload.currencyHint === "string" ? payload.currencyHint : "unknown";
  const localeHint = typeof payload.localeHint === "string" ? payload.localeHint : "unknown";

  return {
    model: env.OPENAI_MODEL || DEFAULT_OPENAI_MODEL,
    input: [
      {
        role: "system",
        content: [
          {
            type: "input_text",
            text: [
              "You are a receipt parsing auditor for a shared expense app.",
              "Return strict JSON only through the requested schema.",
              "Validate that item totals sum to subtotalMinor and subtotalMinor plus fees equals totalMinor.",
              "If there is a mismatch, identify likely OCR price mistakes from the image.",
              "Remove VAT, IVA, GST, or tax rows that are already included in the printed total instead of treating them as additive fees.",
              "For rows with quantity greater than 1, check whether the extracted line total incorrectly used the unit price.",
              "Receipt quantities must be positive whole numbers. Do not return fractional quantities.",
              "Merchant, item, and fee labels must be non-empty. Currency must be a three-letter ISO code.",
              "Item unitPriceMinor and totalPriceMinor must be positive. Discount fees must be negative and other fees must be positive.",
              "Do not invent items. Prefer corrections where digits are visually similar.",
              "Return corrected JSON, corrections, and reviewWarnings."
            ].join(" ")
          }
        ]
      },
      {
        role: "user",
        content: [
          {
            type: "input_text",
            text: [
              `Audit this extracted receipt. Locale hint: ${localeHint}. Currency hint: ${currencyHint}.`,
              "Extracted JSON:",
              JSON.stringify(extractedReceipt)
            ].join("\n")
          },
          {
            type: "input_image",
            image_url: `data:${normalizedReceiptImageMimeType(payload.mimeType)};base64,${payload.imageBase64}`,
            detail: "high"
          }
        ]
      }
    ],
    text: {
      format: {
        type: "json_schema",
        name: "receipt_parse_audit",
        strict: true,
        schema: receiptResponseSchema
      }
    }
  };
}

function normalizeParsedReceipt(receipt) {
  if (!receipt || typeof receipt !== "object" || Array.isArray(receipt)) {
    return receipt;
  }

  const items = Array.isArray(receipt.items)
    ? receipt.items.map((item) => {
        const totalPriceMinor = Number.isInteger(item?.totalPriceMinor) ? item.totalPriceMinor : 0;
        const candidates = Array.isArray(item?.candidatesMinor)
          ? item.candidatesMinor.filter((candidate) => Number.isInteger(candidate) && candidate > 0)
          : [];
        const candidateValues = totalPriceMinor > 0 ? [totalPriceMinor, ...candidates] : candidates;
        return {
          ...item,
          name: typeof item?.name === "string" ? item.name.trim() : item?.name,
          confidence: typeof item?.confidence === "number" ? item.confidence : receipt.confidence || 0,
          candidatesMinor: uniqueIntegers(candidateValues),
          needsReview: Boolean(item?.needsReview)
        };
      })
    : [];
  const fees = Array.isArray(receipt.fees)
    ? receipt.fees.map((fee) => ({
        ...fee,
        type: typeof fee?.type === "string" ? fee.type.trim().toUpperCase() : fee?.type,
        label: typeof fee?.label === "string" ? fee.label.trim() : fee?.label
      }))
    : [];

  return {
    ...receipt,
    merchantName: typeof receipt.merchantName === "string" ? receipt.merchantName.trim() : receipt.merchantName,
    currency: normalizeReceiptCurrency(receipt.currency),
    items,
    fees,
    corrections: Array.isArray(receipt.corrections) ? receipt.corrections : [],
    reviewWarnings: Array.isArray(receipt.reviewWarnings) ? receipt.reviewWarnings : []
  };
}

function uniqueIntegers(values) {
  return Array.from(new Set(values.filter(Number.isInteger)));
}

function normalizeReceiptCurrency(currency) {
  if (typeof currency !== "string") return currency;
  const trimmed = currency.trim();
  const uppercase = trimmed.toUpperCase();
  return /^[A-Z]{3}$/.test(uppercase) ? uppercase : trimmed;
}

function validateAndroidCompatibleReceipt(receipt) {
  if (!receipt || typeof receipt !== "object" || Array.isArray(receipt)) {
    return invalidReceiptDomain("not_object", "receipt");
  }

  if (typeof receipt.merchantName !== "string" || receipt.merchantName.trim().length === 0) {
    return invalidReceiptDomain("blank_merchant_name", "merchantName");
  }

  if (typeof receipt.currency !== "string" || !/^[A-Z]{3}$/.test(receipt.currency)) {
    return invalidReceiptDomain("invalid_currency", "currency");
  }

  if (!Array.isArray(receipt.items) || receipt.items.length === 0) {
    return invalidReceiptDomain("no_items", "items");
  }

  for (const [index, item] of receipt.items.entries()) {
    const itemPath = `items[${index}]`;
    if (!item || typeof item !== "object") {
      return invalidReceiptDomain("invalid_item", itemPath);
    }
    if (typeof item.name !== "string" || item.name.trim().length === 0) {
      return invalidReceiptDomain("blank_item_name", `${itemPath}.name`);
    }
    if (!Number.isInteger(item.quantity) || item.quantity <= 0) {
      return invalidReceiptDomain("invalid_item_quantity", `${itemPath}.quantity`);
    }
    if (!Number.isInteger(item.unitPriceMinor) || item.unitPriceMinor <= 0) {
      return invalidReceiptDomain("non_positive_unit_price", `${itemPath}.unitPriceMinor`);
    }
    if (!Number.isInteger(item.totalPriceMinor) || item.totalPriceMinor <= 0) {
      return invalidReceiptDomain("non_positive_total_price", `${itemPath}.totalPriceMinor`);
    }
    if (!Array.isArray(item.candidatesMinor) || !item.candidatesMinor.every((candidate) => Number.isInteger(candidate) && candidate > 0)) {
      return invalidReceiptDomain("invalid_item_candidates", `${itemPath}.candidatesMinor`);
    }
  }

  if (!Array.isArray(receipt.fees)) {
    return invalidReceiptDomain("invalid_fees", "fees");
  }

  for (const [index, fee] of receipt.fees.entries()) {
    const feePath = `fees[${index}]`;
    if (!fee || typeof fee !== "object") {
      return invalidReceiptDomain("invalid_fee", feePath);
    }
    if (typeof fee.label !== "string" || fee.label.trim().length === 0) {
      return invalidReceiptDomain("blank_fee_label", `${feePath}.label`);
    }
    if (!Number.isInteger(fee.amountMinor)) {
      return invalidReceiptDomain("invalid_fee_amount", `${feePath}.amountMinor`);
    }
    if (String(fee.type || "").toUpperCase() === "DISCOUNT") {
      if (fee.amountMinor >= 0) {
        return invalidReceiptDomain("invalid_discount_amount", `${feePath}.amountMinor`);
      }
    } else if (fee.amountMinor <= 0) {
      return invalidReceiptDomain("non_positive_fee_amount", `${feePath}.amountMinor`);
    }
  }

  if (!Number.isInteger(receipt.totalMinor) || receipt.totalMinor < 0) {
    return invalidReceiptDomain("invalid_total", "totalMinor");
  }

  if (receipt.subtotalMinor !== null && receipt.subtotalMinor !== undefined && !Number.isInteger(receipt.subtotalMinor)) {
    return invalidReceiptDomain("invalid_subtotal", "subtotalMinor");
  }

  return { valid: true };
}

function invalidReceiptDomain(reason, fieldPath) {
  return {
    valid: false,
    reason,
    fieldPath
  };
}

function reconcileReceiptSubtotal(receipt) {
  if (!isValidParsedReceipt(receipt) || !Number.isInteger(receipt.subtotalMinor)) {
    return receipt;
  }

  receipt = sanitizeIncludedTaxFees(receipt);

  const itemSum = sumItemTotals(receipt.items);
  const feeSum = sumFeeAmounts(receipt.fees);
  if (itemSum === receipt.subtotalMinor && receipt.subtotalMinor + feeSum === receipt.totalMinor) {
    return withTotalMismatchWarningIfNeeded(receipt);
  }

  const replacement = chooseSingleCandidateReplacement(receipt.items, itemSubtotalTargets(receipt));
  if (!replacement) {
    return withTotalMismatchWarningIfNeeded(
      withReviewWarning(
        receipt,
        `Receipt item sum ${itemSum} does not match expected item subtotal.`
      )
    );
  }

  const items = receipt.items.map((item, index) => {
    if (index !== replacement.index) return item;

    return {
      ...item,
      totalPriceMinor: replacement.toMinor,
      unitPriceMinor: correctedUnitPrice(item, replacement.toMinor),
      needsReview: true,
      candidatesMinor: uniquePositiveIntegers([replacement.toMinor, item.totalPriceMinor, ...item.candidatesMinor])
    };
  });

  const correction = {
    field: `items[${replacement.index}].totalPriceMinor`,
    itemName: receipt.items[replacement.index].name || null,
    fromMinor: replacement.fromMinor,
    toMinor: replacement.toMinor,
    reason: correctionReason(replacement)
  };

  return withTotalMismatchWarningIfNeeded({
    ...receipt,
    subtotalMinor: replacement.targetSubtotal,
    items,
    corrections: [...receipt.corrections, correction]
  });
}

function sanitizeIncludedTaxFees(receipt) {
  const keptFees = [];
  const corrections = [];

  receipt.fees.forEach((fee, index) => {
    if (shouldRemoveIncludedTaxFee(receipt, fee, index)) {
      corrections.push({
        field: `fees[${index}].amountMinor`,
        itemName: null,
        fromMinor: fee.amountMinor,
        toMinor: 0,
        reason: "Removed included VAT/tax duplicated from receipt total."
      });
      return;
    }

    keptFees.push(fee);
  });

  if (corrections.length === 0) return receipt;

  return {
    ...receipt,
    fees: keptFees,
    corrections: [...receipt.corrections, ...corrections]
  };
}

function shouldRemoveIncludedTaxFee(receipt, fee, feeIndex) {
  if (!isTaxLikeFee(fee) || fee.amountMinor <= 0) return false;
  if (isIncludedTaxLabel(fee.label)) return true;
  if (fee.amountMinor === receipt.totalMinor || fee.amountMinor === receipt.subtotalMinor) return true;

  const feesWithoutCurrent = receipt.fees.filter((_, index) => index !== feeIndex);
  return isReceiptReconciledWithFees(receipt, feesWithoutCurrent);
}

function isReceiptReconciledWithFees(receipt, fees) {
  const itemSum = sumItemTotals(receipt.items);
  const feeSum = sumFeeAmounts(fees);
  if (Number.isInteger(receipt.subtotalMinor)) {
    return itemSum === receipt.subtotalMinor && receipt.subtotalMinor + feeSum === receipt.totalMinor;
  }

  return itemSum + feeSum === receipt.totalMinor;
}

function isTaxLikeFee(fee) {
  const label = normalizeText(fee.label);
  return String(fee.type || "").toUpperCase() === "TAX" || /\b(tax|vat|iva|gst|mwst|tva)\b/.test(label);
}

function isIncludedTaxLabel(label) {
  const normalized = normalizeText(label);
  return [
    "di cui iva",
    "iva inclusa",
    "vat included",
    "incl vat",
    "includes tax",
    "tax included",
    "mwst enthalten",
    "tva incluse",
    "iva incluido"
  ].some((phrase) => normalized.includes(phrase));
}

function normalizeText(value) {
  return String(value || "")
    .toLowerCase()
    .replace(/[._-]/g, " ")
    .replace(/\s+/g, " ")
    .trim();
}

function itemSubtotalTargets(receipt) {
  return uniqueIntegers([
    receipt.subtotalMinor,
    receipt.totalMinor - sumFeeAmounts(receipt.fees)
  ]).filter((target) => target > 0);
}

function chooseSingleCandidateReplacement(items, targetSubtotals) {
  const currentSum = sumItemTotals(items);
  const options = [];

  items.forEach((item, index) => {
    const fromMinor = item.totalPriceMinor;
    for (const candidate of correctionCandidates(item)) {
      if (candidate.amountMinor === fromMinor) continue;
      for (const targetSubtotal of targetSubtotals) {
        if (currentSum - fromMinor + candidate.amountMinor !== targetSubtotal) continue;
        options.push({
          index,
          fromMinor,
          toMinor: candidate.amountMinor,
          targetSubtotal,
          reason: candidate.reason,
          priority: candidate.priority,
          confidence: typeof item.confidence === "number" ? item.confidence : 0,
          delta: Math.abs(candidate.amountMinor - fromMinor),
          needsReview: Boolean(item.needsReview)
        });
      }
    }
  });

  options.sort((left, right) => {
    if (left.needsReview !== right.needsReview) return left.needsReview ? -1 : 1;
    if (left.priority !== right.priority) return left.priority - right.priority;
    if (left.confidence !== right.confidence) return right.confidence - left.confidence;
    return left.delta - right.delta;
  });

  return options.length === 1 ? options[0] : null;
}

function correctionCandidates(item) {
  const candidates = [];
  for (const amountMinor of quantityLineTotalCandidates(item)) {
    candidates.push({ amountMinor, reason: "quantity_line_total", priority: 0 });
  }
  for (const amountMinor of item.candidatesMinor || []) {
    candidates.push({ amountMinor, reason: "candidate", priority: 1 });
  }
  for (const amountMinor of visuallySimilarSingleDigitTotals(item.totalPriceMinor)) {
    candidates.push({ amountMinor, reason: "visual_digit", priority: 2 });
  }

  const seen = new Set();
  return candidates.filter((candidate) => {
    if (!Number.isInteger(candidate.amountMinor) || candidate.amountMinor <= 0) return false;
    if (seen.has(candidate.amountMinor)) return false;
    seen.add(candidate.amountMinor);
    return true;
  });
}

function quantityLineTotalCandidates(item) {
  if (!Number.isInteger(item.quantity) || item.quantity <= 1) return [];
  return uniqueIntegers([
    item.totalPriceMinor * item.quantity,
    item.unitPriceMinor * item.quantity
  ]);
}

function uniquePositiveIntegers(values) {
  return uniqueIntegers(values).filter((value) => value > 0);
}

function visuallySimilarSingleDigitTotals(value) {
  const digits = String(value);
  return Array.from(digits).flatMap((digit, index) =>
    (VISUALLY_SIMILAR_DIGITS[digit] || [])
      .map((replacement) => Number(digits.slice(0, index) + replacement + digits.slice(index + 1)))
      .filter(Number.isInteger)
  );
}

function correctionReason(replacement) {
  if (replacement.reason === "quantity_line_total") {
    return `Corrected quantity line total to match expected item subtotal ${replacement.targetSubtotal}; unit price was likely parsed as the line total.`;
  }
  if (replacement.reason === "visual_digit") {
    return `Corrected to match expected item subtotal ${replacement.targetSubtotal}; digit likely misread.`;
  }
  return `Corrected to match expected item subtotal ${replacement.targetSubtotal}.`;
}

function sumItemTotals(items) {
  return items.reduce((sum, item) => sum + item.totalPriceMinor, 0);
}

function sumFeeAmounts(fees) {
  return fees.reduce((sum, fee) => sum + fee.amountMinor, 0);
}

function correctedUnitPrice(item, totalPriceMinor) {
  const quantity = item.quantity;
  if (Number.isInteger(quantity) && quantity > 0 && totalPriceMinor % quantity === 0) {
    return totalPriceMinor / quantity;
  }

  return item.unitPriceMinor;
}

function withReviewWarning(receipt, warning) {
  if (receipt.reviewWarnings.includes(warning)) return receipt;
  return {
    ...receipt,
    reviewWarnings: [...receipt.reviewWarnings, warning]
  };
}

function withTotalMismatchWarningIfNeeded(receipt) {
  const feeSum = sumFeeAmounts(receipt.fees);
  const expectedTotal = receipt.subtotalMinor + feeSum;
  if (expectedTotal === receipt.totalMinor) {
    return receipt;
  }

  return withReviewWarning(
    receipt,
    `Receipt subtotal plus fees ${expectedTotal} does not match printed total ${receipt.totalMinor}.`
  );
}

function isReceiptSubtotalReconciled(receipt) {
  return (
    !Number.isInteger(receipt.subtotalMinor) ||
    (sumItemTotals(receipt.items) === receipt.subtotalMinor &&
      receipt.subtotalMinor + sumFeeAmounts(receipt.fees) === receipt.totalMinor)
  );
}

function receiptOpenAiTimeout(env) {
  const configured = Number(env.OPENAI_RECEIPT_TIMEOUT_MS);
  return Number.isSafeInteger(configured) && configured > 0 ? configured : DEFAULT_RECEIPT_OPENAI_TIMEOUT_MILLIS;
}

async function auditReceiptIfNeeded(payload, receipt, env, fetcher, requestId) {
  try {
    const auditRequestStart = Date.now();
    const response = await fetcher(OPENAI_RESPONSES_URL, {
      method: "POST",
      headers: {
        Authorization: `Bearer ${env.OPENAI_API_KEY}`,
        "Content-Type": "application/json"
      },
      body: JSON.stringify(openAiReceiptAuditRequest(payload, receipt, env)),
      signal: AbortSignal.timeout(receiptOpenAiTimeout(env))
    });
    logReceiptParseTiming(env, requestId, "audit_openai_request", auditRequestStart, {
      status: response.status,
      ok: response.ok
    }, !response.ok);

    const auditResponseJsonStart = Date.now();
    const responseJson = await response.json();
    logReceiptParseTiming(env, requestId, "audit_response_json", auditResponseJsonStart, {
      status: response.status,
      ok: response.ok
    }, !response.ok);
    if (!response.ok) {
      return receipt;
    }

    const auditNormalizeStart = Date.now();
    const outputText = extractOpenAiOutputText(responseJson);
    if (!outputText) {
      logReceiptParseTiming(env, requestId, "audit_response_normalize", auditNormalizeStart, {
        valid: false,
        reason: "missing_output_text"
      }, true);
      return receipt;
    }

    const auditedReceipt = normalizeParsedReceipt(JSON.parse(outputText));
    if (!isValidParsedReceipt(auditedReceipt)) {
      logReceiptParseTiming(env, requestId, "audit_response_normalize", auditNormalizeStart, {
        ...receiptSummaryMetadata(auditedReceipt),
        valid: false
      }, true);
      return receipt;
    }
    logReceiptParseTiming(env, requestId, "audit_response_normalize", auditNormalizeStart, {
      ...receiptSummaryMetadata(auditedReceipt),
      valid: true
    });

    const auditReconciliationStart = Date.now();
    const reconciledReceipt = reconcileReceiptSubtotal(auditedReceipt);
    logReceiptParseTiming(env, requestId, "audit_reconciliation", auditReconciliationStart, {
      ...receiptSummaryMetadata(reconciledReceipt),
      reconciled: isReceiptSubtotalReconciled(reconciledReceipt)
    });
    return reconciledReceipt;
  } catch (error) {
    logReceiptParseTiming(env, requestId, "audit_exception", Date.now(), {
      errorType: error?.name || "Error"
    }, true);
    return receipt;
  }
}

function extractOpenAiOutputText(responseJson) {
  if (typeof responseJson.output_text === "string") {
    return responseJson.output_text;
  }

  for (const output of responseJson.output || []) {
    for (const content of output.content || []) {
      if (typeof content.text === "string") {
        return content.text;
      }
    }
  }

  return null;
}

function isValidParsedReceipt(receipt) {
  return (
    receipt &&
    typeof receipt === "object" &&
    !Array.isArray(receipt) &&
    typeof receipt.merchantName === "string" &&
    typeof receipt.currency === "string" &&
    Array.isArray(receipt.items) &&
    receipt.items.every(isValidParsedReceiptItem) &&
    Array.isArray(receipt.fees) &&
    receipt.fees.every(isValidParsedReceiptFee) &&
    Number.isInteger(receipt.subtotalMinor) &&
    Number.isInteger(receipt.totalMinor) &&
    typeof receipt.confidence === "number" &&
    Array.isArray(receipt.corrections) &&
    receipt.corrections.every(isValidParsedCorrection) &&
    Array.isArray(receipt.reviewWarnings) &&
    receipt.reviewWarnings.every((warning) => typeof warning === "string")
  );
}

function isValidParsedReceiptItem(item) {
  return (
    item &&
    typeof item === "object" &&
    typeof item.name === "string" &&
    typeof item.quantity === "number" &&
    Number.isInteger(item.unitPriceMinor) &&
    Number.isInteger(item.totalPriceMinor) &&
    typeof item.confidence === "number" &&
    Array.isArray(item.candidatesMinor) &&
    item.candidatesMinor.every(Number.isInteger) &&
    typeof item.needsReview === "boolean"
  );
}

function isValidParsedReceiptFee(fee) {
  return (
    fee &&
    typeof fee === "object" &&
    typeof fee.type === "string" &&
    typeof fee.label === "string" &&
    Number.isInteger(fee.amountMinor)
  );
}

function isValidParsedCorrection(correction) {
  return (
    correction &&
    typeof correction === "object" &&
    typeof correction.field === "string" &&
    (typeof correction.itemName === "string" || correction.itemName === null) &&
    Number.isInteger(correction.fromMinor) &&
    Number.isInteger(correction.toMinor) &&
    typeof correction.reason === "string"
  );
}

async function renderGuestExpenseResponse(shareId, request, env) {
  const row = await findExpenseByShareId(shareId, env);
  if (!row) {
    return htmlResponse(
      renderGuestErrorPage(
        "Expense not found",
        "This share link is missing, expired, or was typed incorrectly."
      ),
      404
    );
  }

  if (isPasscodeProtected(row) && !(await hasGuestAccess(row, request, env))) {
    const queryAccessResponse = await verifyGuestAccessQueryResponse(row, request, env);
    if (queryAccessResponse) {
      return queryAccessResponse;
    }
    return htmlResponse(renderGuestPasscodePage(shareId));
  }

  return htmlResponse(renderGuestExpensePage(expenseApiResponse(row)));
}

async function verifyGuestAccessQueryResponse(row, request, env) {
  const url = new URL(request.url);
  if (!url.searchParams.has("code")) {
    return null;
  }

  const rateLimit = await checkGuestAccessRateLimit(row.share_id, request, env);
  if (rateLimit.limited) {
    return htmlResponse(
      renderGuestPasscodePage(
        row.share_id,
        "Too many incorrect attempts. Please wait a few minutes and try again."
      ),
      429
    );
  }

  const passcode = normalizeGuestPasscode(url.searchParams.get("code"));
  const isValid = Boolean(passcode) && (await verifyGuestPasscode(passcode, row));

  if (!isValid) {
    await recordGuestAccessFailure(row.share_id, rateLimit.clientKeyHash, env);
    return htmlResponse(
      renderGuestPasscodePage(row.share_id, "That code does not match. Check the share message and try again."),
      401
    );
  }

  await clearGuestAccessFailures(row.share_id, rateLimit.clientKeyHash, env);
  return redirectToGuestExpense(row.share_id, {
    "Set-Cookie": await createGuestAccessCookie(row.share_id, request, env)
  });
}

async function verifyGuestAccessResponse(shareId, request, env) {
  const row = await findExpenseByShareId(shareId, env);
  if (!row) {
    return htmlResponse(
      renderGuestErrorPage(
        "Link unavailable",
        "This share link is missing, expired, or was typed incorrectly."
      ),
      404
    );
  }

  if (!isPasscodeProtected(row)) {
    return redirectToGuestExpense(shareId);
  }

  const rateLimit = await checkGuestAccessRateLimit(shareId, request, env);
  if (rateLimit.limited) {
    return htmlResponse(
      renderGuestPasscodePage(
        shareId,
        "Too many incorrect attempts. Please wait a few minutes and try again."
      ),
      429
    );
  }

  const formData = await request.formData();
  const passcode = normalizeGuestPasscode(formData.get("passcode"));
  const isValid = Boolean(passcode) && (await verifyGuestPasscode(passcode, row));

  if (!isValid) {
    await recordGuestAccessFailure(shareId, rateLimit.clientKeyHash, env);
    return htmlResponse(
      renderGuestPasscodePage(shareId, "That code does not match. Check the share message and try again."),
      401
    );
  }

  await clearGuestAccessFailures(shareId, rateLimit.clientKeyHash, env);
  return redirectToGuestExpense(shareId, {
    "Set-Cookie": await createGuestAccessCookie(shareId, request, env)
  });
}

function renderGuestExpensePage(expense) {
  const participants = Array.isArray(expense.participants) ? expense.participants : [];
  const receipt = expense.receipt && typeof expense.receipt === "object" ? expense.receipt : {};
  const summary = expense.summary && typeof expense.summary === "object" ? expense.summary : {};
  const settlementRows = Array.isArray(summary.settlementRows) ? summary.settlementRows : [];
  const participantSummaries = Array.isArray(summary.participantSummaries)
    ? summary.participantSummaries
    : [];
  const items = Array.isArray(receipt.items) ? receipt.items : [];
  const descriptiveItems = Array.isArray(receipt.descriptiveItems) ? receipt.descriptiveItems : [];
  const fees = Array.isArray(receipt.fees) ? receipt.fees : [];
  const itemAssignments = Array.isArray(expense.itemAssignments) ? expense.itemAssignments : [];
  const feeAllocations = Array.isArray(expense.feeAllocations) ? expense.feeAllocations : [];
  const baseAllocation = expense.baseAllocation && typeof expense.baseAllocation === "object"
    ? expense.baseAllocation
    : null;
  const currency = receipt.currency || expense.currency || "USD";
  const totalMinor = firstNumber(receipt.totalMinor, summary.totalMinor, summary.receiptTotalMinor);
  const participantDetails = buildParticipantDetails({
    participants,
    payerParticipantId: expense.payerParticipantId,
    participantSummaries,
    settlementRows,
    items,
    fees,
    itemAssignments,
    feeAllocations,
    baseAllocation,
    descriptiveItems,
    pricingMode: receipt.pricingMode,
    currency
  });

  return `<!doctype html>
<html lang="en">
<head>
  <meta charset="utf-8">
  <meta name="viewport" content="width=device-width, initial-scale=1">
  <title>${escapeHtml(expense.title || "Split Pay expense")}</title>
  <link rel="preconnect" href="https://fonts.googleapis.com">
  <link rel="preconnect" href="https://fonts.gstatic.com" crossorigin>
  <link rel="stylesheet" href="https://fonts.googleapis.com/css2?family=Lato:wght@400;700&family=Rubik:wght@500;600;700&display=swap">
  <style>${guestCss()}</style>
</head>
<body>
  ${renderGuestBrandHeader()}
  <main>
    <section class="hero">
      <div class="eyebrow">Shared expense</div>
      <h1>${escapeHtml(formatMerchantName(receipt.merchantName || expense.title || "Shared expense"))}</h1>
      <div class="total">${formatMoney(totalMinor, currency)}</div>
      <p>${escapeHtml(formatDate(receipt.transactionDate || receipt.date))}</p>
      <div class="paid"><span>Paid by</span><strong>${escapeHtml(participantName(expense.payerParticipantId, participants))}</strong></div>
    </section>
    <section class="panel">
      <h2>Settlement summary</h2>
      ${renderSettlementRows(settlementRows, participants, currency)}
    </section>
    <section class="panel">
      <h2>Breakdown by person</h2>
      ${renderParticipantDetails(participantDetails, currency)}
    </section>
    <section class="notice">This is a read-only guest view.</section>
  </main>
  ${renderGuestFooter()}
</body>
</html>`;
}

function renderGuestPasscodePage(shareId, errorMessage = "") {
  return `<!doctype html>
<html lang="en">
<head>
  <meta charset="utf-8">
  <meta name="viewport" content="width=device-width, initial-scale=1">
  <title>Enter passcode - Split Pay</title>
  <link rel="preconnect" href="https://fonts.googleapis.com">
  <link rel="preconnect" href="https://fonts.gstatic.com" crossorigin>
  <link rel="stylesheet" href="https://fonts.googleapis.com/css2?family=Lato:wght@400;700&family=Rubik:wght@500;600;700&display=swap">
  <style>${guestCss()}</style>
</head>
<body>
  ${renderGuestBrandHeader()}
  <main>
    <section class="hero compact">
      <div class="eyebrow">Shared expense</div>
      <h1>Enter guest code</h1>
      <p class="muted">Use the four-letter code from the share message to view this expense.</p>
    </section>
    <section class="panel">
      <form class="passcode-form" method="post" action="/e/${encodeURIComponent(shareId)}/access">
        <label for="passcode">Guest code</label>
        <input id="passcode" name="passcode" type="text" inputmode="text" autocomplete="one-time-code" maxlength="4" pattern="[A-Za-z]{4}" required>
        ${errorMessage ? `<p class="error-text">${escapeHtml(errorMessage)}</p>` : ""}
        <button type="submit">Unlock expense</button>
      </form>
    </section>
  </main>
  ${renderGuestFooter()}
</body>
</html>`;
}

function renderGuestErrorPage(title, message) {
  return `<!doctype html>
<html lang="en">
<head>
  <meta charset="utf-8">
  <meta name="viewport" content="width=device-width, initial-scale=1">
  <title>${escapeHtml(title)} - Split Pay</title>
  <link rel="preconnect" href="https://fonts.googleapis.com">
  <link rel="preconnect" href="https://fonts.gstatic.com" crossorigin>
  <link rel="stylesheet" href="https://fonts.googleapis.com/css2?family=Lato:wght@400;700&family=Rubik:wght@500;600;700&display=swap">
  <style>${guestCss()}</style>
</head>
<body>
  ${renderGuestBrandHeader()}
  <main>
    <section class="error-card">
      <div class="icon">!</div>
      <h1>${escapeHtml(title)}</h1>
      <p>${escapeHtml(message)}</p>
    </section>
  </main>
  ${renderGuestFooter()}
</body>
</html>`;
}

function renderGuestBrandHeader() {
  return `<header class="topbar">
    ${SPLIT_PAY_WORDMARK_SVG}
  </header>`;
}

function renderGuestFooter() {
  return `<footer>Powered by Split Pay</footer>`;
}

function renderSettlementRows(rows, participants, currency) {
  if (rows.length === 0) {
    return `<p class="muted">No settlement payments needed.</p>`;
  }

  return rows
    .map((row) => {
      const from = participantName(row.fromParticipantId, participants);
      const to = participantName(row.toParticipantId, participants);
      const amount = firstNumber(row.amountMinor, row.amount);
      return `<div class="row strong"><span>${escapeHtml(from)} owes ${escapeHtml(to)}</span><b>${formatMoney(
        amount,
        currency
      )}</b></div>`;
    })
    .join("");
}

function renderParticipantSummaries(summaries, participants, currency) {
  if (summaries.length === 0) {
    return `<p class="muted">Participant shares are unavailable.</p>`;
  }

  return summaries
    .map((summary) => {
      const name = participantName(summary.participantId, participants);
      const share = firstNumber(summary.shareMinor, summary.personShareMinor, summary.personShare);
      const paid = firstNumber(summary.paidMinor, summary.amountPaidMinor, summary.amountPaid);
      return `<div class="row"><span>${escapeHtml(name)}</span><span>Share ${formatMoney(
        share,
        currency
      )} · Paid ${formatMoney(paid, currency)}</span></div>`;
    })
    .join("");
}

function renderParticipantDetails(details, currency) {
  if (details.length === 0) {
    return `<p class="muted">Participant details are unavailable.</p>`;
  }

  return details
    .map((detail, index) => {
      const settlement = detail.settlementLines.length
        ? detail.settlementLines.map((line) => `<div class="mini-row">${escapeHtml(line)}</div>`).join("")
        : `<div class="mini-row muted">No payment action needed.</div>`;
      return `<details class="person" ${index === 0 ? "open" : ""}>
        <summary>
          <span>
            <strong>${escapeHtml(detail.name)}</strong>
            ${detail.isPayer ? `<small>Payer</small>` : ""}
          </span>
          <b>${formatMoney(detail.shareMinor, currency)}</b>
        </summary>
        <div class="person-body">
          <div class="totals-grid">
            <div><span>${detail.totalOnly ? "Overall total split" : "Items"}</span><b>${formatMoney(
              detail.totalOnly ? detail.baseShareMinor : detail.itemTotalMinor,
              currency
            )}</b></div>
            <div><span>Fees</span><b>${formatMoney(detail.feeTotalMinor, currency)}</b></div>
            <div><span>Discounts</span><b>${formatMoney(detail.discountCreditMinor, currency)}</b></div>
            <div><span>Paid</span><b>${formatMoney(detail.paidMinor, currency)}</b></div>
            <div><span>Total share</span><b>${formatMoney(detail.shareMinor, currency)}</b></div>
          </div>
          ${detail.totalOnly
            ? renderUnpricedRows("Descriptive items", detail.descriptiveItems, "No descriptive items were provided.")
            : renderDetailRows("Items", detail.items, currency, { emptyMessage: "No assigned items." })}
          ${renderDetailRows("Fees", detail.fees, currency, { hideWhenEmpty: true })}
          ${renderDetailRows("Discounts", detail.discounts, currency, { hideWhenEmpty: true })}
          <div class="subsection">
            <h3>Settlement</h3>
            ${settlement}
          </div>
        </div>
      </details>`;
    })
    .join("");
}

function renderUnpricedRows(title, rows, emptyMessage) {
  if (!rows.length) {
    return `<div class="subsection"><h3>${escapeHtml(title)}</h3><p class="muted">${escapeHtml(emptyMessage)}</p></div>`;
  }
  return `<div class="subsection">
    <h3>${escapeHtml(title)}</h3>
    ${rows.map((row) => `<div class="detail-row"><span>${escapeHtml(row.label)}<small>${escapeHtml(row.meta)}</small></span></div>`).join("")}
  </div>`;
}

function renderDetailRows(title, rows, currency, options = {}) {
  if (!rows.length) {
    if (options.hideWhenEmpty) {
      return "";
    }

    return `<div class="subsection"><h3>${escapeHtml(title)}</h3><p class="muted">${escapeHtml(
      options.emptyMessage || "No details available."
    )}</p></div>`;
  }

  return `<div class="subsection">
    <h3>${escapeHtml(title)}</h3>
    ${rows
      .map(
        (row) =>
          `<div class="detail-row"><span>${escapeHtml(row.label)}<small>${escapeHtml(row.meta)}</small></span><b>${formatMoney(
            row.amountMinor,
            currency
          )}</b></div>`
      )
      .join("")}
  </div>`;
}

function buildParticipantDetails({
  participants,
  payerParticipantId,
  participantSummaries,
  settlementRows,
  items,
  fees,
  itemAssignments,
  feeAllocations,
  baseAllocation,
  descriptiveItems,
  pricingMode,
  currency
}) {
  const participantIds = new Set([
    ...participants.map((participant) => participant.id),
    ...participantSummaries.map((summary) => summary.participantId)
  ]);

  return Array.from(participantIds)
    .map((participantId) => {
      const summary = participantSummaries.find((candidate) => candidate.participantId === participantId) || {};
      const itemRows = itemAssignments.flatMap((assignment) => {
        const item = items.find((candidate) => candidate.id === assignment.receiptItemId) || {};
        return assignmentSharesForParticipant(assignment, participantId).map((share) => ({
          label: item.name || assignment.receiptItemId || "Receipt item",
          meta: itemShareMeta(assignment, share),
          amountMinor: firstNumber(share.amountMinor, share.amount)
        }));
      });
      const feeRows = [];
      const discountRows = [];
      feeAllocations.forEach((allocation) => {
        const fee = fees.find((candidate) => candidate.id === allocation.feeId) || {};
        assignmentSharesForParticipant(allocation, participantId).forEach((share) => {
          const row = {
            label: fee.label || fee.type || allocation.feeId || "Fee",
            meta: feeAllocationMeta(allocation),
            amountMinor: firstNumber(share.amountMinor, share.amount)
          };
          if (isDiscountFee(fee) || row.amountMinor < 0) {
            discountRows.push({ ...row, amountMinor: -Math.abs(row.amountMinor) });
          } else {
            feeRows.push(row);
          }
        });
      });

      const settlementLines = settlementRows
        .filter((row) => row.fromParticipantId === participantId || row.toParticipantId === participantId)
        .map((row) => {
          const amount = formatMoney(firstNumber(row.amountMinor, row.amount), currency);
          if (row.fromParticipantId === participantId) {
            return `Owes ${participantName(row.toParticipantId, participants)} ${amount}`;
          }
          return `Receives ${amount} from ${participantName(row.fromParticipantId, participants)}`;
        });

      const baseShare = Array.isArray(baseAllocation?.shares)
        ? baseAllocation.shares.find((share) => share.participantId === participantId)
        : null;

      return {
        participantId,
        name: participantName(participantId, participants),
        isPayer: participantId === payerParticipantId,
        itemTotalMinor: firstNumber(summary.assignedItemTotalMinor, summary.assignedItemTotal),
        baseShareMinor: firstNumber(summary.baseShareMinor, baseShare?.amountMinor),
        feeTotalMinor: firstNumber(summary.allocatedFeeTotalMinor, summary.allocatedFeeTotal),
        discountCreditMinor: firstNumber(summary.discountCreditTotalMinor, summary.discountCreditTotal),
        shareMinor: firstNumber(summary.shareMinor, summary.personShareMinor, summary.personShare),
        paidMinor: firstNumber(summary.paidMinor, summary.amountPaidMinor, summary.amountPaid),
        netBalanceMinor: firstNumber(summary.netBalanceMinor, summary.netBalance),
        items: itemRows,
        descriptiveItems: descriptiveItems.map((item) => ({
          label: item.name || "Expense detail",
          meta: Number.isFinite(item.quantity) ? `${item.quantity} unit${item.quantity === 1 ? "" : "s"}` : "Unpriced"
        })),
        totalOnly: pricingMode === "TOTAL_ONLY",
        fees: feeRows,
        discounts: discountRows,
        settlementLines
      };
    })
    .sort((left, right) => {
      if (left.participantId === payerParticipantId) return -1;
      if (right.participantId === payerParticipantId) return 1;
      const leftOrder = participants.find((participant) => participant.id === left.participantId)?.creationOrder ?? 0;
      const rightOrder = participants.find((participant) => participant.id === right.participantId)?.creationOrder ?? 0;
      return leftOrder - rightOrder;
    });
}

function assignmentSharesForParticipant(assignment, participantId) {
  return Array.isArray(assignment.shares)
    ? assignment.shares.filter((share) => share.participantId === participantId)
    : [];
}

function itemShareMeta(assignment, share) {
  const mode = formatModeLabel(assignment.mode);
  const extras = [];
  if (Number.isFinite(share.quantity)) {
    extras.push(`${share.quantity} unit${share.quantity === 1 ? "" : "s"}`);
  }
  if (Number.isFinite(share.percentageBasisPoints)) {
    extras.push(`${formatBasisPoints(share.percentageBasisPoints)}`);
  }
  return [mode, ...extras].filter(Boolean).join(" · ");
}

function feeAllocationMeta(allocation) {
  return formatModeLabel(allocation.mode);
}

function formatModeLabel(value) {
  return String(value || "")
    .replace(/([a-z])([A-Z])/g, "$1 $2")
    .replace(/_/g, " ")
    .trim()
    .toLowerCase()
    .replace(/\b\w/g, (character) => character.toUpperCase()) || "Assigned";
}

function formatBasisPoints(value) {
  return `${(value / 100).toLocaleString("en", { maximumFractionDigits: 2 })}%`;
}

function redirectToGuestExpense(shareId, headers = {}) {
  return new Response(null, {
    status: 303,
    headers: {
      Location: `/e/${encodeURIComponent(shareId)}`,
      ...headers
    }
  });
}

function isPasscodeProtected(row) {
  return Boolean(row?.guest_passcode_hash && row?.guest_passcode_salt);
}

async function hasGuestAccess(row, request, env) {
  const headerPasscode = normalizeGuestPasscode(request.headers.get("X-Setry-Guest-Passcode"));
  if (headerPasscode && (await verifyGuestPasscode(headerPasscode, row))) {
    return true;
  }

  return verifyGuestAccessCookie(request, row.share_id, env);
}

export function normalizeGuestPasscode(value) {
  if (typeof value !== "string") {
    return null;
  }

  const normalized = value.trim().toUpperCase();
  return /^[A-Z]{4}$/.test(normalized) ? normalized : null;
}

export async function createGuestPasscodeMaterial(passcode) {
  const saltBytes = new Uint8Array(16);
  crypto.getRandomValues(saltBytes);
  const salt = base64UrlEncode(saltBytes);
  return {
    salt,
    hash: await hashGuestPasscode(passcode, salt)
  };
}

async function verifyGuestPasscode(passcode, row) {
  const expected = row.guest_passcode_hash;
  const actual = await hashGuestPasscode(passcode, row.guest_passcode_salt);
  return constantTimeEqual(actual, expected);
}

async function hashGuestPasscode(passcode, salt) {
  const input = new TextEncoder().encode(`${salt}:${passcode}`);
  const digest = await crypto.subtle.digest("SHA-256", input);
  return base64UrlEncode(new Uint8Array(digest));
}

async function createGuestAccessCookie(shareId, request, env) {
  const expiresAt = Math.floor(Date.now() / 1000) + GUEST_ACCESS_TTL_SECONDS;
  const payload = base64UrlEncode(
    new TextEncoder().encode(
      JSON.stringify({
        shareId,
        exp: expiresAt
      })
    )
  );
  const signature = await signGuestAccessValue(payload, env);
  const secure = new URL(request.url).protocol === "https:" ? "; Secure" : "";
  return `${GUEST_ACCESS_COOKIE}=${payload}.${signature}; Max-Age=${GUEST_ACCESS_TTL_SECONDS}; Path=/; HttpOnly; SameSite=Lax${secure}`;
}

async function verifyGuestAccessCookie(request, shareId, env) {
  const cookieValue = parseCookie(request.headers.get("Cookie"))[GUEST_ACCESS_COOKIE];
  if (!cookieValue) {
    return false;
  }

  const [payload, signature] = cookieValue.split(".");
  if (!payload || !signature) {
    return false;
  }

  const expectedSignature = await signGuestAccessValue(payload, env);
  if (!constantTimeEqual(signature, expectedSignature)) {
    return false;
  }

  try {
    const parsed = JSON.parse(new TextDecoder().decode(base64UrlDecode(payload)));
    return parsed.shareId === shareId && Number.isFinite(parsed.exp) && parsed.exp > Math.floor(Date.now() / 1000);
  } catch {
    return false;
  }
}

async function signGuestAccessValue(value, env) {
  const secret = env.GUEST_ACCESS_COOKIE_SECRET || "setry-local-guest-access-secret";
  const key = await crypto.subtle.importKey(
    "raw",
    new TextEncoder().encode(secret),
    { name: "HMAC", hash: "SHA-256" },
    false,
    ["sign"]
  );
  const signature = await crypto.subtle.sign("HMAC", key, new TextEncoder().encode(value));
  return base64UrlEncode(new Uint8Array(signature));
}

async function checkGuestAccessRateLimit(shareId, request, env) {
  const clientKeyHash = await guestAccessClientKeyHash(request, env);
  const attempt = await findGuestAccessAttempt(shareId, clientKeyHash, env);
  if (attempt?.locked_until && new Date(attempt.locked_until).getTime() > Date.now()) {
    return {
      clientKeyHash,
      limited: true
    };
  }

  return {
    clientKeyHash,
    limited: false
  };
}

async function recordGuestAccessFailure(shareId, clientKeyHash, env) {
  if (!env.EXPENSES_DB) {
    return;
  }

  const current = await findGuestAccessAttempt(shareId, clientKeyHash, env);
  const updatedAt = new Date().toISOString();
  const previousUpdatedAt = current?.updated_at ? new Date(current.updated_at).getTime() : 0;
  const countBase = Date.now() - previousUpdatedAt > GUEST_ACCESS_LOCKOUT_MS ? 0 : Number(current?.failed_count || 0);
  const failedCount = countBase + 1;
  const lockedUntil =
    failedCount >= GUEST_ACCESS_MAX_FAILURES
      ? new Date(Date.now() + GUEST_ACCESS_LOCKOUT_MS).toISOString()
      : null;

  await env.EXPENSES_DB
    .prepare(
      [
        "INSERT INTO guest_access_attempts",
        "(share_id, client_key_hash, failed_count, locked_until, updated_at)",
        "VALUES (?, ?, ?, ?, ?)",
        "ON CONFLICT(share_id, client_key_hash) DO UPDATE SET",
        "failed_count = excluded.failed_count,",
        "locked_until = excluded.locked_until,",
        "updated_at = excluded.updated_at"
      ].join(" ")
    )
    .bind(shareId, clientKeyHash, failedCount, lockedUntil, updatedAt)
    .run();
}

async function clearGuestAccessFailures(shareId, clientKeyHash, env) {
  if (!env.EXPENSES_DB) {
    return;
  }

  await env.EXPENSES_DB
    .prepare(
      [
        "INSERT INTO guest_access_attempts",
        "(share_id, client_key_hash, failed_count, locked_until, updated_at)",
        "VALUES (?, ?, 0, NULL, ?)",
        "ON CONFLICT(share_id, client_key_hash) DO UPDATE SET",
        "failed_count = 0, locked_until = NULL, updated_at = excluded.updated_at"
      ].join(" ")
    )
    .bind(shareId, clientKeyHash, new Date().toISOString())
    .run();
}

async function findGuestAccessAttempt(shareId, clientKeyHash, env) {
  if (!env.EXPENSES_DB) {
    return null;
  }

  return env.EXPENSES_DB
    .prepare(
      [
        "SELECT failed_count, locked_until, updated_at",
        "FROM guest_access_attempts",
        "WHERE share_id = ? AND client_key_hash = ?"
      ].join(" ")
    )
    .bind(shareId, clientKeyHash)
    .first();
}

async function guestAccessClientKeyHash(request, env) {
  const ip =
    request.headers.get("CF-Connecting-IP") ||
    request.headers.get("X-Forwarded-For") ||
    request.headers.get("Fastly-Client-IP") ||
    "unknown";
  const userAgent = request.headers.get("User-Agent") || "unknown";
  const secret = env.GUEST_ACCESS_COOKIE_SECRET || "setry-local-guest-access-secret";
  const digest = await crypto.subtle.digest(
    "SHA-256",
    new TextEncoder().encode(`${secret}:${ip}:${userAgent}`)
  );
  return base64UrlEncode(new Uint8Array(digest));
}

function parseCookie(header) {
  if (!header) {
    return {};
  }

  return Object.fromEntries(
    header.split(";").map((cookie) => {
      const [name, ...valueParts] = cookie.trim().split("=");
      return [name, valueParts.join("=")];
    })
  );
}

function base64UrlEncode(bytes) {
  const binary = Array.from(bytes, (byte) => String.fromCharCode(byte)).join("");
  return btoa(binary).replace(/\+/g, "-").replace(/\//g, "_").replace(/=+$/g, "");
}

function base64UrlDecode(value) {
  const base64 = value.replace(/-/g, "+").replace(/_/g, "/").padEnd(Math.ceil(value.length / 4) * 4, "=");
  const binary = atob(base64);
  return Uint8Array.from(binary, (character) => character.charCodeAt(0));
}

function constantTimeEqual(left, right) {
  if (typeof left !== "string" || typeof right !== "string") {
    return false;
  }

  let diff = left.length ^ right.length;
  const length = Math.max(left.length, right.length);
  for (let index = 0; index < length; index += 1) {
    diff |= (left.charCodeAt(index) || 0) ^ (right.charCodeAt(index) || 0);
  }

  return diff === 0;
}

function isDiscountFee(fee) {
  return String(fee?.type || "").toUpperCase() === "DISCOUNT" || firstNumber(fee?.amountMinor) < 0;
}

function participantName(participantId, participants) {
  const participant = participants.find((person) => person.id === participantId);
  return participant?.name || participantId || "Someone";
}

function firstNumber(...values) {
  return values.find((value) => Number.isFinite(value)) ?? 0;
}

function formatMoney(minor, currency) {
  return new Intl.NumberFormat("en", {
    style: "currency",
    currency,
    currencyDisplay: "narrowSymbol"
  }).format(minor / 100);
}

function formatDate(value) {
  if (typeof value !== "string" || value.trim().length === 0) {
    return "Date not set";
  }

  const normalized = value.trim();
  const isoDateMatch = normalized.match(/^(\d{4})-(\d{2})-(\d{2})$/);
  if (isoDateMatch) {
    const [, yearText, monthText, dayText] = isoDateMatch;
    const year = Number(yearText);
    const month = Number(monthText);
    const day = Number(dayText);
    if (isValidCalendarDate(year, month, day)) {
      return `${day} ${MONTH_LABELS[month - 1]} ${year}`;
    }
  }

  const parsed = new Date(normalized);
  if (!Number.isNaN(parsed.getTime())) {
    return `${parsed.getUTCDate()} ${MONTH_LABELS[parsed.getUTCMonth()]} ${parsed.getUTCFullYear()}`;
  }

  return "Date not set";
}

function isValidCalendarDate(year, month, day) {
  if (month < 1 || month > 12 || day < 1 || day > 31) return false;
  const date = new Date(Date.UTC(year, month - 1, day));
  return date.getUTCFullYear() === year && date.getUTCMonth() === month - 1 && date.getUTCDate() === day;
}

function formatMerchantName(value) {
  const name = String(value || "").trim().replace(/\s+/g, " ");
  if (!name) return "Shared expense";

  const withPolishedSeparators = name.replace(/\s+-\s+/g, " – ");
  if (!isMostlyUppercase(withPolishedSeparators)) {
    return withPolishedSeparators;
  }

  return withPolishedSeparators.replace(/[A-Z0-9]+(?:'[A-Z0-9]+)?/g, (word) => titleCaseWord(word));
}

function isMostlyUppercase(value) {
  const letters = value.replace(/[^A-Za-z]/g, "");
  return letters.length >= 4 && letters === letters.toUpperCase();
}

function titleCaseWord(word) {
  if (/^\d+$/.test(word)) return word;
  return word.charAt(0).toUpperCase() + word.slice(1).toLowerCase();
}

function isValidShareId(value) {
  return typeof value === "string" && /^[0-9A-Za-z]{8,12}$/.test(value);
}

function htmlResponse(body, status = 200) {
  return new Response(body, {
    status,
    headers: {
      "Content-Type": "text/html; charset=utf-8"
    }
  });
}

function escapeHtml(value) {
  return String(value).replace(/[&<>"']/g, (character) => {
    switch (character) {
      case "&":
        return "&amp;";
      case "<":
        return "&lt;";
      case ">":
        return "&gt;";
      case '"':
        return "&quot;";
      default:
        return "&#39;";
    }
  });
}

// Figma SPLIT PAY design tokens (docs/design/figma/tokens.md), matching the Android v2 app.
function guestCss() {
  return `
    :root {
      color-scheme: light;
      --bg-canvas: #F5F8F6; --bg-surface: #FFFFFF; --bg-subtle: #ECF1EE; --bg-brand: #00AA66; --bg-brand-soft: #E9F9F1; --bg-inverse: #0B2B20;
      --text-primary: #0B2B20; --text-secondary: #5B6F66; --text-disabled: #8FA39A; --text-inverse: #FFFFFF; --text-link: #007A4A;
      --action-primary: #007A4A; --action-primary-pressed: #00613B;
      --border-subtle: #DCE5E0; --border-strong: #C3D0C9; --border-focus: #007A4A;
      --status-owed: #007A4A; --status-owed-bg: #E9F9F1; --status-owe: #B54A00; --status-owe-bg: #FFF3E6; --status-danger: #C42B24; --status-danger-bg: #FFEDEB;
      --radius-sm: 12px; --radius-md: 16px; --radius-lg: 24px; --radius-full: 999px;
      --shadow-card: 0 2px 8px rgba(11, 43, 32, 0.05);
      --font-display: Rubik, ui-sans-serif, system-ui, -apple-system, "Segoe UI", sans-serif;
      --font-body: Lato, ui-sans-serif, system-ui, -apple-system, "Segoe UI", sans-serif;
      font-family: var(--font-body); background: var(--bg-canvas); color: var(--text-primary);
    }
    * { box-sizing: border-box; }
    body { margin: 0; min-height: 100vh; background: var(--bg-canvas); font-size: 17px; line-height: 24px; }
    .topbar { height: 64px; display: grid; place-items: center; background: var(--bg-brand); }
    .brand-logo { height: 20px; width: auto; display: block; }
    main { width: min(100%, 480px); margin: 0 auto; padding: 24px 20px 32px; }
    .hero { text-align: center; padding: 12px 0 8px; }
    .eyebrow { display: inline-flex; border-radius: var(--radius-full); padding: 4px 12px; background: var(--bg-brand-soft); color: var(--status-owed); font-size: 13px; line-height: 18px; font-weight: 700; }
    h1, h2, .total, .strong, .passcode-form input, .passcode-form button { font-family: var(--font-display); }
    h1 { margin: 12px auto 8px; max-width: 18ch; font-size: 32px; line-height: 38px; font-weight: 700; letter-spacing: -1px; overflow-wrap: anywhere; }
    h2 { margin: 0 0 12px; font-size: 20px; line-height: 26px; font-weight: 600; letter-spacing: -0.5px; }
    h3 { margin: 0 0 8px; font-size: 13px; line-height: 18px; font-weight: 700; color: var(--text-secondary); }
    .total { font-size: 64px; line-height: 68px; font-weight: 600; letter-spacing: -2px; }
    .paid { display: inline-flex; align-items: center; gap: 6px; max-width: 100%; margin-top: 16px; padding: 8px 16px; border: 1px solid var(--border-subtle); border-radius: var(--radius-full); background: var(--bg-surface); color: var(--text-secondary); }
    .paid strong { min-width: 0; overflow: hidden; text-overflow: ellipsis; white-space: nowrap; color: var(--text-primary); }
    .panel, .error-card { margin-top: 24px; border-radius: var(--radius-lg); background: var(--bg-surface); padding: 20px; box-shadow: var(--shadow-card); }
    .row { display: flex; justify-content: space-between; gap: 16px; padding: 12px 0; border-top: 1px solid var(--border-subtle); }
    .row:first-of-type { border-top: 0; }
    .strong { font-size: 17px; line-height: 24px; font-weight: 500; }
    .muted { color: var(--text-secondary); }
    .compact { padding-top: 36px; }
    .fees { margin-top: 12px; border-top: 1px solid var(--border-strong); }
    .passcode-form { display: grid; gap: 12px; }
    .passcode-form label { color: var(--text-primary); font-size: 13px; line-height: 18px; font-weight: 700; }
    .passcode-form input { width: 100%; border: 1px solid var(--border-subtle); border-radius: var(--radius-md); padding: 14px 16px; background: var(--bg-surface); color: var(--text-primary); font-size: 24px; line-height: 30px; font-weight: 600; letter-spacing: 0.32em; text-align: center; text-transform: uppercase; }
    .passcode-form input:focus { outline: none; border: 2px solid var(--border-focus); }
    .passcode-form button { border: 0; border-radius: var(--radius-full); min-height: 56px; padding: 16px 24px; background: var(--action-primary); color: var(--text-inverse); font-weight: 500; font-size: 17px; cursor: pointer; }
    .passcode-form button:active { background: var(--action-primary-pressed); }
    .error-text { margin: 0; color: var(--status-danger); font-size: 13px; line-height: 18px; }
    .person { border-top: 1px solid var(--border-subtle); }
    .person:first-of-type { border-top: 0; }
    .person summary { cursor: pointer; list-style: none; display: flex; justify-content: space-between; align-items: center; gap: 16px; padding: 14px 0; min-height: 56px; }
    .person summary::-webkit-details-marker { display: none; }
    .person summary span { display: grid; gap: 2px; }
    .person summary small { color: var(--text-secondary); font-size: 13px; line-height: 18px; }
    .person-body { padding: 0 0 16px; }
    .totals-grid { display: grid; grid-template-columns: repeat(2, minmax(0, 1fr)); gap: 8px; margin-bottom: 16px; }
    .totals-grid div { border-radius: var(--radius-sm); padding: 12px; background: var(--bg-subtle); display: grid; gap: 2px; }
    .totals-grid span { color: var(--text-secondary); font-size: 13px; line-height: 18px; }
    .subsection { margin-top: 16px; }
    .subsection:empty { display: none; }
    .detail-row, .mini-row { display: flex; justify-content: space-between; gap: 16px; padding: 8px 0; border-top: 1px solid var(--border-subtle); font-size: 15px; line-height: 22px; }
    .detail-row span { display: grid; gap: 2px; }
    .detail-row small { color: var(--text-secondary); font-size: 13px; line-height: 18px; }
    .notice { margin-top: 24px; text-align: center; border-radius: var(--radius-md); padding: 12px 16px; color: var(--text-secondary); background: var(--bg-subtle); font-size: 13px; line-height: 18px; }
    .error-card { text-align: center; padding: 32px 24px; }
    .icon { width: 56px; height: 56px; margin: 0 auto 16px; border-radius: var(--radius-full); display: grid; place-items: center; background: var(--status-danger-bg); color: var(--status-danger); font-family: var(--font-display); font-weight: 700; }
    footer { padding: 24px; text-align: center; color: var(--text-secondary); font-size: 13px; line-height: 18px; }
    @media (min-width: 760px) {
      main { width: min(100%, 560px); padding-top: 32px; }
      h1 { max-width: 22ch; }
    }
  `;
}

export function jsonResponse(body, status = 200, headers = {}) {
  return new Response(JSON.stringify(body), {
    status,
    headers: {
      "Content-Type": "application/json",
      ...headers
    }
  });
}
