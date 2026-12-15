// Integer-only money math for balances and display conversion (see CALCULATIONS.md).

export const RATE_SCALE = 1_000_000_000n;

/** Minor-unit digits of an ISO 4217 currency (USD 2, JPY 0, KWD 3); 2 when unknown. */
export function currencyDigits(currency: string): number {
  try {
    return new Intl.NumberFormat("en", { style: "currency", currency }).resolvedOptions().maximumFractionDigits ?? 2;
  } catch {
    return 2;
  }
}

/** numerator / denominator rounded half to even; denominator must be positive. */
export function divideHalfEven(numerator: bigint, denominator: bigint): bigint {
  if (denominator <= 0n) throw new RangeError("denominator must be positive");
  const negative = numerator < 0n;
  const absolute = negative ? -numerator : numerator;
  let quotient = absolute / denominator;
  const remainder = absolute % denominator;
  const twice = remainder * 2n;
  if (twice > denominator || (twice === denominator && quotient % 2n === 1n)) quotient += 1n;
  return negative ? -quotient : quotient;
}

/** Rate from → to, given both against the same base (USD per Open Exchange Rates). */
export function crossRateScaled(baseToFrom: bigint, baseToTo: bigint): bigint {
  return divideHalfEven(baseToTo * RATE_SCALE, baseToFrom);
}

/** Converts minor units between currencies with a scaled rate (units of `to` per one `from`). */
export function convertMinor(minor: bigint, fromDigits: number, toDigits: number, rateScaled: bigint): bigint {
  const numerator = minor * rateScaled * 10n ** BigInt(toDigits);
  const denominator = RATE_SCALE * 10n ** BigInt(fromDigits);
  return divideHalfEven(numerator, denominator);
}

export interface CurrencyAmount {
  currency: string;
  amountMinor: bigint;
}

/**
 * One total in [displayCurrency] from per-currency amounts. Returns null when a needed rate is
 * missing. `rates` maps a currency to its USD-based scaled rate (USD itself is 10^9).
 */
export function convertedTotal(
  amounts: CurrencyAmount[],
  displayCurrency: string,
  rates: Map<string, bigint>,
): { amountMinor: bigint; approximate: boolean } | null {
  const nonZero = amounts.filter((amount) => amount.amountMinor !== 0n);
  const displayDigits = currencyDigits(displayCurrency);
  let total = 0n;
  for (const amount of nonZero) {
    if (amount.currency === displayCurrency) {
      total += amount.amountMinor;
      continue;
    }
    const from = rateFor(amount.currency, rates);
    const to = rateFor(displayCurrency, rates);
    if (from === null || to === null) return null;
    total += convertMinor(amount.amountMinor, currencyDigits(amount.currency), displayDigits, crossRateScaled(from, to));
  }
  return { amountMinor: total, approximate: nonZero.some((amount) => amount.currency !== displayCurrency) };
}

function rateFor(currency: string, rates: Map<string, bigint>): bigint | null {
  if (currency === "USD") return RATE_SCALE;
  return rates.get(currency) ?? null;
}

export function isCurrencyCode(value: unknown): value is string {
  return typeof value === "string" && /^[A-Z]{3}$/u.test(value);
}
