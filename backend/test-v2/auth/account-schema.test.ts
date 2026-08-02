import assert from "node:assert/strict";
import test from "node:test";
import { bootstrapSchema, profilePatchSchema } from "../../src/v2/schemas";

const legalAcceptance = { termsVersion: "2026-07-23", privacyVersion: "2026-07-23" };

test("bootstrap accepts only the Friends-ready public profile and photo consent", () => {
  const parsed = bootstrapSchema.safeParse({
    displayName: "Dana",
    username: "dana_user",
    importGooglePhoto: true,
    legalAcceptance,
  });
  assert.equal(parsed.success, true);
  assert.equal(bootstrapSchema.safeParse({
    displayName: "Dana",
    username: "dana_user",
    importGooglePhoto: true,
    legalAcceptance,
    email: "not-accepted@example.test",
  }).success, false, "identity fields are rejected rather than trusted from Android");
});

for (const username of ["ab", "1dana", "dana__user", "dana-lee", "dana_", "a".repeat(25)]) {
  test(`username validation rejects ${username}`, () => {
    assert.equal(profilePatchSchema.safeParse({ displayName: "Dana", username }).success, false);
  });
}

test("username validation normalizes uppercase input", () => {
  const parsed = profilePatchSchema.parse({ displayName: "Dana", username: "Dana_User" });
  assert.equal(parsed.username, "dana_user");
});
