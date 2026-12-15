import assert from "node:assert/strict";
import test from "node:test";
import { parseOpenExchangeRates, runExchangeRateRefresh, scaleDecimal } from "../../src/v2/rates";

test("decimal rates scale to 9-digit integers without floating point", () => {
  assert.equal(scaleDecimal("1", 9), 1_000_000_000n);
  assert.equal(scaleDecimal("41.2534", 9), 41_253_400_000n);
  assert.equal(scaleDecimal("0.000012345678912", 9), 12_346n);
  assert.equal(scaleDecimal("1.0000000005", 9), 1_000_000_000n); // tie to even
  assert.equal(scaleDecimal("1.0000000015", 9), 1_000_000_002n); // tie to even
  assert.equal(scaleDecimal("1.00000000051", 9), 1_000_000_001n);
  assert.equal(scaleDecimal("1.5e-3", 9), 1_500_000n);
  assert.equal(scaleDecimal("2E3", 9), 2_000_000_000_000n);
  assert.equal(scaleDecimal("-1", 9), null);
  assert.equal(scaleDecimal("abc", 9), null);
});

test("Open Exchange Rates body parses to a base, a UTC date, and scaled rates", () => {
  const parsed = parseOpenExchangeRates(
    '{"disclaimer":"x","license":"y","timestamp":1765843200,"base":"USD","rates":{"EUR":0.851234,"UAH":41.2534,"JPY":155.1,"BAD":1}}',
  );
  assert.ok(parsed);
  assert.equal(parsed.base, "USD");
  assert.equal(parsed.rateDate, "2025-12-16");
  assert.equal(parsed.rates.get("EUR"), 851_234_000n);
  assert.equal(parsed.rates.get("UAH"), 41_253_400_000n);
  assert.equal(parsed.rates.has("BAD"), true); // shape-valid codes are kept; unused ones are harmless
  assert.equal(parseOpenExchangeRates("not json"), null);
  assert.equal(parseOpenExchangeRates('{"base":"USD","timestamp":1,"rates":{}}'), null);
});

test("refresh does nothing without the app ID or the database", async () => {
  let called = false;
  const fetcher = (async () => {
    called = true;
    return new Response("{}");
  }) as unknown as typeof fetch;
  await runExchangeRateRefresh({ ACCOUNT_FOUNDATION_ENABLED: "true" }, fetcher);
  await runExchangeRateRefresh({ OPEN_EXCHANGE_RATES_APP_ID: "x", ACCOUNT_FOUNDATION_ENABLED: "true" }, fetcher);
  assert.equal(called, false);
});
