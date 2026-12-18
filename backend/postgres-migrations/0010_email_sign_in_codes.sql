-- Phase 6.1: email + 6-digit code sign-in. One pending code per email address. Both columns are
-- keyed HMACs (Worker secret EMAIL_CODE_KEY): neither the address nor the code is stored.
-- Forward-only and safe to re-run.

CREATE TABLE IF NOT EXISTS email_sign_in_codes (
    email_key TEXT PRIMARY KEY,
    code_hash TEXT NOT NULL,
    expires_at TIMESTAMPTZ NOT NULL,
    failed_attempts INTEGER NOT NULL DEFAULT 0 CHECK (failed_attempts >= 0),
    created_at TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE INDEX IF NOT EXISTS email_sign_in_codes_expires_at_idx ON email_sign_in_codes (expires_at);
