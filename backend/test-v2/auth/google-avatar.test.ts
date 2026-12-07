import assert from "node:assert/strict";
import test from "node:test";
import { hasValidImageSignature, isSafeGooglePhotoUrl } from "../../src/v2/account";

test("Google avatar source accepts only HTTPS googleusercontent hosts", () => {
  assert.equal(isSafeGooglePhotoUrl("https://lh3.googleusercontent.com/profile/photo"), true);
  assert.equal(isSafeGooglePhotoUrl("https://googleusercontent.com/photo"), true);
  assert.equal(isSafeGooglePhotoUrl("http://lh3.googleusercontent.com/photo"), false);
  assert.equal(isSafeGooglePhotoUrl("https://googleusercontent.com.evil.test/photo"), false);
  assert.equal(isSafeGooglePhotoUrl("https://example.test/photo"), false);
  assert.equal(isSafeGooglePhotoUrl("not-a-url"), false);
});

test("Google avatar copy validates MIME and binary signature", () => {
  assert.equal(hasValidImageSignature("image/jpeg", Uint8Array.of(0xff, 0xd8, 0xff)), true);
  assert.equal(hasValidImageSignature(
    "image/png",
    Uint8Array.of(0x89, 0x50, 0x4e, 0x47, 0x0d, 0x0a, 0x1a, 0x0a),
  ), true);
  assert.equal(hasValidImageSignature(
    "image/webp",
    new TextEncoder().encode("RIFF0000WEBP"),
  ), true);
  assert.equal(hasValidImageSignature("image/jpeg", new TextEncoder().encode("<html>")), false);
  assert.equal(hasValidImageSignature("image/gif", Uint8Array.of(0x47, 0x49, 0x46)), false);
});
