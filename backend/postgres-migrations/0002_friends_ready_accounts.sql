-- Forward-only account foundation for Friends. Migration 0001 may already be
-- applied in development, so deprecated columns are relaxed rather than removed.

ALTER TABLE users ALTER COLUMN verified_email DROP NOT NULL;
ALTER TABLE users ADD COLUMN IF NOT EXISTS deleted_at TIMESTAMPTZ;

ALTER TABLE profiles ALTER COLUMN default_currency DROP NOT NULL;
ALTER TABLE profiles ALTER COLUMN locale DROP NOT NULL;
ALTER TABLE profiles ADD COLUMN IF NOT EXISTS username_normalized TEXT;
ALTER TABLE profiles ADD COLUMN IF NOT EXISTS avatar_object_key TEXT;
ALTER TABLE profiles ADD COLUMN IF NOT EXISTS avatar_import_state TEXT NOT NULL DEFAULT 'NONE'
    CHECK (avatar_import_state IN ('NONE', 'PENDING', 'READY', 'FAILED'));
ALTER TABLE profiles ADD COLUMN IF NOT EXISTS avatar_import_version BIGINT NOT NULL DEFAULT 0;
ALTER TABLE profiles ADD COLUMN IF NOT EXISTS avatar_updated_at TIMESTAMPTZ;

UPDATE profiles
SET username_normalized = lower(username)
WHERE username_normalized IS NULL;

ALTER TABLE profiles ALTER COLUMN username_normalized SET NOT NULL;
CREATE UNIQUE INDEX IF NOT EXISTS uq_profiles_username_normalized
    ON profiles(username_normalized);

ALTER TABLE idempotency_records ADD COLUMN IF NOT EXISTS request_hash TEXT;
ALTER TABLE idempotency_records ADD COLUMN IF NOT EXISTS expires_at TIMESTAMPTZ;
UPDATE idempotency_records
SET request_hash = COALESCE(request_hash, 'legacy'),
    expires_at = COALESCE(expires_at, created_at + interval '24 hours')
WHERE request_hash IS NULL OR expires_at IS NULL;
ALTER TABLE idempotency_records ALTER COLUMN request_hash SET NOT NULL;
ALTER TABLE idempotency_records ALTER COLUMN expires_at SET NOT NULL;

CREATE INDEX IF NOT EXISTS idx_username_reservations_expiry
    ON username_reservations(expires_at);
CREATE INDEX IF NOT EXISTS idx_account_deletions_due
    ON account_deletion_requests(recover_until)
    WHERE cancelled_at IS NULL AND erased_at IS NULL;
CREATE INDEX IF NOT EXISTS idx_outbox_account_pending
    ON outbox_events(event_type, created_at)
    WHERE processed_at IS NULL;

CREATE TABLE IF NOT EXISTS account_rate_limits (
    principal_hash TEXT NOT NULL,
    operation TEXT NOT NULL,
    window_start TIMESTAMPTZ NOT NULL,
    request_count INTEGER NOT NULL CHECK (request_count > 0),
    PRIMARY KEY (principal_hash, operation, window_start)
);
CREATE INDEX IF NOT EXISTS idx_account_rate_limits_cleanup
    ON account_rate_limits(window_start);

-- The runtime role is created by environment provisioning. These grants are
-- intentionally conditional so the migration is portable to CI PostgreSQL.
DO $$
BEGIN
    IF EXISTS (SELECT 1 FROM pg_roles WHERE rolname = 'evenup_dev_worker') THEN
        GRANT USAGE ON SCHEMA public TO evenup_dev_worker;
        GRANT SELECT, INSERT, UPDATE, DELETE ON ALL TABLES IN SCHEMA public TO evenup_dev_worker;
        ALTER DEFAULT PRIVILEGES IN SCHEMA public
            GRANT SELECT, INSERT, UPDATE, DELETE ON TABLES TO evenup_dev_worker;
    END IF;
END
$$;
