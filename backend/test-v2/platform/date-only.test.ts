import assert from "node:assert/strict";
import test from "node:test";
import { dateOnly } from "../../src/v2/platform";

test("dateOnly gives a date column as YYYY-MM-DD", () => {
  assert.equal(dateOnly(new Date(Date.UTC(2026, 11, 17))), "2026-12-17");
  assert.equal(dateOnly("2026-12-17"), "2026-12-17");
  assert.equal(dateOnly("2026-12-17T00:00:00.000Z"), "2026-12-17");
  assert.equal(dateOnly(null), null);
  assert.equal(dateOnly(undefined), null);
  assert.equal(dateOnly(new Date(Number.NaN)), null);
});
