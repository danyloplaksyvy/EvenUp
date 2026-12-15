import type { Sql } from "postgres";
import { database } from "./platform";
import type { WorkerEnv } from "./types";

/** Fixed-point scale for stored rates: rate_scaled = rate × 10^9. */
export const RATE_SCALE_DIGITS = 9;
const RATE_SOURCE = "openexchangerates";
const LATEST_URL = "https://openexchangerates.org/api/latest.json";
const FETCH_TIMEOUT_MS = 10_000;

export interface ParsedRates {
  base: string;
  rateDate: string;
  rates: Map<string, bigint>;
}

/**
 * Parses an Open Exchange Rates `latest.json` body without going through binary floating point:
 * each rate is read from the raw JSON text and scaled to an integer with exactly
 * [RATE_SCALE_DIGITS] decimals (half-even). Returns null when the body is not usable.
 */
export function parseOpenExchangeRates(body: string): ParsedRates | null {
  let parsed: { base?: unknown; timestamp?: unknown; rates?: unknown };
  try {
    parsed = JSON.parse(body);
  } catch {
    return null;
  }
  if (typeof parsed.base !== "string" || !/^[A-Z]{3}$/u.test(parsed.base)) return null;
  if (typeof parsed.timestamp !== "number" || !Number.isSafeInteger(parsed.timestamp)) return null;
  if (!parsed.rates || typeof parsed.rates !== "object") return null;

  const ratesBlock = /"rates"\s*:\s*\{([^}]*)\}/u.exec(body)?.[1];
  if (!ratesBlock) return null;
  const rates = new Map<string, bigint>();
  for (const match of ratesBlock.matchAll(/"([A-Z]{3})"\s*:\s*([0-9]+(?:\.[0-9]+)?(?:[eE][+-]?[0-9]+)?)/gu)) {
    const scaled = scaleDecimal(match[2], RATE_SCALE_DIGITS);
    if (scaled !== null && scaled > 0n) rates.set(match[1], scaled);
  }
  if (rates.size === 0) return null;
  const rateDate = new Date(parsed.timestamp * 1000).toISOString().slice(0, 10);
  return { base: parsed.base, rateDate, rates };
}

/** "41.2534" with 9 digits → 41253400000n; rounds half-even past the last digit. */
export function scaleDecimal(text: string, digits: number): bigint | null {
  const match = /^([0-9]+)(?:\.([0-9]+))?(?:[eE]([+-]?[0-9]+))?$/u.exec(text);
  if (!match) return null;
  let integerPart = match[1];
  let fraction = match[2] ?? "";
  const exponent = Number(match[3] ?? "0");
  if (!Number.isSafeInteger(exponent) || Math.abs(exponent) > 30) return null;
  // Move the decimal point for exponent notation.
  if (exponent > 0) {
    const shifted = fraction.padEnd(exponent, "0");
    integerPart += shifted.slice(0, exponent);
    fraction = shifted.slice(exponent);
  } else if (exponent < 0) {
    const shift = -exponent;
    const padded = integerPart.padStart(shift + 1, "0");
    fraction = padded.slice(padded.length - shift) + fraction;
    integerPart = padded.slice(0, padded.length - shift);
  }
  const kept = fraction.slice(0, digits).padEnd(digits, "0");
  const rest = fraction.slice(digits);
  let value = BigInt(integerPart) * 10n ** BigInt(digits) + BigInt(kept || "0");
  if (rest.length > 0) {
    const first = Number(rest[0]);
    const beyondHalf = rest.slice(1).split("").some((c) => c !== "0");
    if (first > 5 || (first === 5 && beyondHalf) || (first === 5 && !beyondHalf && value % 2n === 1n)) {
      value += 1n;
    }
  }
  return value;
}

/**
 * Fetches the latest rates once per UTC day on the hourly cron. Runs only when the Open Exchange
 * Rates app ID is configured as a secret and the database is bound; failures are logged without
 * details and retried on the next run.
 */
export async function runExchangeRateRefresh(env: WorkerEnv, fetcher: typeof fetch = fetch): Promise<void> {
  const appId = env.OPEN_EXCHANGE_RATES_APP_ID;
  if (!appId || !env.HYPERDRIVE?.connectionString || env.ACCOUNT_FOUNDATION_ENABLED !== "true") return;
  const sql = database(env);
  try {
    const today = new Date().toISOString().slice(0, 10);
    const [existing] = await sql`
      SELECT 1 FROM exchange_rates WHERE base_currency = 'USD' AND rate_date = ${today}::date LIMIT 1
    `;
    if (existing) return;

    const response = await fetcher(`${LATEST_URL}?app_id=${encodeURIComponent(appId)}`, {
      signal: AbortSignal.timeout(FETCH_TIMEOUT_MS),
      headers: { Accept: "application/json" },
    });
    if (!response.ok) {
      console.error(JSON.stringify({ event: "exchange_rates_refresh_failed", status: response.status }));
      return;
    }
    const parsed = parseOpenExchangeRates(await response.text());
    if (!parsed) {
      console.error(JSON.stringify({ event: "exchange_rates_refresh_failed", code: "UNPARSEABLE" }));
      return;
    }
    await storeRates(sql, parsed);
  } catch {
    console.error(JSON.stringify({ event: "exchange_rates_refresh_failed", code: "EXCEPTION" }));
  } finally {
    await sql.end();
  }
}

export async function storeRates(sql: Sql, parsed: ParsedRates): Promise<void> {
  const rows = [...parsed.rates].map(([quote, scaled]) => ({
    base_currency: parsed.base,
    quote_currency: quote,
    rate_date: parsed.rateDate,
    rate_scaled: scaled.toString(),
    source: RATE_SOURCE,
  }));
  await sql`
    INSERT INTO exchange_rates ${sql(rows)}
    ON CONFLICT (base_currency, quote_currency, rate_date) DO NOTHING
  `;
}
