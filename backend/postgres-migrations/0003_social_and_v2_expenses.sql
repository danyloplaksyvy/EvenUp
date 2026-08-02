-- Setry Friends and authenticated v2 expense foundation.
--
-- This migration is forward-only and safe to re-run. It preserves the early
-- account_expenses rows introduced by 0001 while adding the normalized identity
-- and reliability data required by Friends.

CREATE OR REPLACE FUNCTION setry_lock_social_pair(first_user_id UUID, second_user_id UUID)
RETURNS VOID
LANGUAGE plpgsql
AS $$
BEGIN
    IF first_user_id IS NULL OR second_user_id IS NULL OR first_user_id = second_user_id THEN
        RAISE EXCEPTION 'A social pair requires two distinct users'
            USING ERRCODE = '22023';
    END IF;

    -- The canonical UUID pair is hashed to one transaction-scoped advisory lock.
    -- Hash collisions only add harmless serialization; they cannot weaken safety.
    PERFORM pg_advisory_xact_lock(
        hashtextextended(
            LEAST(first_user_id, second_user_id)::text || ':' ||
            GREATEST(first_user_id, second_user_id)::text,
            0
        )
    );
END
$$;

CREATE TABLE IF NOT EXISTS friend_requests (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    requester_id UUID NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    recipient_id UUID NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    pair_low_id UUID GENERATED ALWAYS AS (LEAST(requester_id, recipient_id)) STORED,
    pair_high_id UUID GENERATED ALWAYS AS (GREATEST(requester_id, recipient_id)) STORED,
    status TEXT NOT NULL DEFAULT 'PENDING'
        CHECK (status IN ('PENDING', 'ACCEPTED', 'DECLINED', 'CANCELLED', 'EXPIRED')),
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    expires_at TIMESTAMPTZ NOT NULL DEFAULT (now() + interval '30 days'),
    resolved_at TIMESTAMPTZ,
    declined_cooldown_until TIMESTAMPTZ,
    CHECK (requester_id <> recipient_id),
    CHECK (expires_at = created_at + interval '30 days'),
    CHECK (resolved_at IS NULL OR resolved_at >= created_at),
    CHECK (
        (status = 'PENDING' AND resolved_at IS NULL AND declined_cooldown_until IS NULL) OR
        (status = 'DECLINED' AND resolved_at IS NOT NULL AND
            declined_cooldown_until = resolved_at + interval '14 days') OR
        (status IN ('ACCEPTED', 'CANCELLED', 'EXPIRED') AND
            resolved_at IS NOT NULL AND declined_cooldown_until IS NULL)
    )
);

CREATE UNIQUE INDEX IF NOT EXISTS uq_pending_friend_request_pair
    ON friend_requests(pair_low_id, pair_high_id)
    WHERE status = 'PENDING';
CREATE INDEX IF NOT EXISTS idx_friend_requests_incoming_page
    ON friend_requests(recipient_id, created_at DESC, id DESC)
    WHERE status = 'PENDING';
CREATE INDEX IF NOT EXISTS idx_friend_requests_outgoing_page
    ON friend_requests(requester_id, created_at DESC, id DESC)
    WHERE status = 'PENDING';
CREATE INDEX IF NOT EXISTS idx_friend_requests_expiry_cleanup
    ON friend_requests(expires_at, id)
    WHERE status = 'PENDING';
CREATE INDEX IF NOT EXISTS idx_friend_requests_decline_cooldown
    ON friend_requests(requester_id, recipient_id, declined_cooldown_until DESC)
    WHERE status = 'DECLINED';

CREATE OR REPLACE FUNCTION setry_prepare_friend_request()
RETURNS TRIGGER
LANGUAGE plpgsql
AS $$
BEGIN
    PERFORM setry_lock_social_pair(NEW.requester_id, NEW.recipient_id);

    IF TG_OP = 'UPDATE' THEN
        IF NEW.requester_id <> OLD.requester_id OR NEW.recipient_id <> OLD.recipient_id OR
           NEW.created_at <> OLD.created_at OR NEW.expires_at <> OLD.expires_at THEN
            RAISE EXCEPTION 'Friend request identity and expiry are immutable'
                USING ERRCODE = '23514';
        END IF;
        IF OLD.status <> 'PENDING' AND NEW.status = 'PENDING' THEN
            RAISE EXCEPTION 'Resolved friend requests cannot become pending again'
                USING ERRCODE = '23514';
        END IF;
    END IF;

    NEW.updated_at := now();
    IF NEW.status = 'PENDING' THEN
        NEW.resolved_at := NULL;
        NEW.declined_cooldown_until := NULL;
    ELSIF NEW.status = 'DECLINED' THEN
        NEW.resolved_at := COALESCE(NEW.resolved_at, now());
        NEW.declined_cooldown_until := NEW.resolved_at + interval '14 days';
    ELSE
        NEW.resolved_at := COALESCE(NEW.resolved_at, now());
        NEW.declined_cooldown_until := NULL;
    END IF;

    IF NEW.status = 'PENDING' AND (
        EXISTS (
            SELECT 1 FROM blocked_users
            WHERE (blocker_id = NEW.requester_id AND blocked_id = NEW.recipient_id)
               OR (blocker_id = NEW.recipient_id AND blocked_id = NEW.requester_id)
        ) OR EXISTS (
            SELECT 1 FROM friendships
            WHERE user_low_id = LEAST(NEW.requester_id, NEW.recipient_id)
              AND user_high_id = GREATEST(NEW.requester_id, NEW.recipient_id)
        )
    ) THEN
        RAISE EXCEPTION 'The social pair is not eligible for a pending request'
            USING ERRCODE = '23514';
    END IF;

    RETURN NEW;
END
$$;

CREATE TABLE IF NOT EXISTS friendships (
    user_low_id UUID NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    user_high_id UUID NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    created_by_request_id UUID REFERENCES friend_requests(id) ON DELETE SET NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    PRIMARY KEY (user_low_id, user_high_id),
    CHECK (user_low_id < user_high_id)
);

CREATE INDEX IF NOT EXISTS idx_friendships_low_page
    ON friendships(user_low_id, created_at DESC, user_high_id DESC);
CREATE INDEX IF NOT EXISTS idx_friendships_high_page
    ON friendships(user_high_id, created_at DESC, user_low_id DESC);

CREATE TABLE IF NOT EXISTS blocked_users (
    blocker_id UUID NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    blocked_id UUID NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    PRIMARY KEY (blocker_id, blocked_id),
    CHECK (blocker_id <> blocked_id)
);

CREATE INDEX IF NOT EXISTS idx_blocked_users_page
    ON blocked_users(blocker_id, created_at DESC, blocked_id DESC);
CREATE INDEX IF NOT EXISTS idx_blocked_users_reverse_lookup
    ON blocked_users(blocked_id, blocker_id);

CREATE OR REPLACE FUNCTION setry_guard_friendship()
RETURNS TRIGGER
LANGUAGE plpgsql
AS $$
BEGIN
    PERFORM setry_lock_social_pair(NEW.user_low_id, NEW.user_high_id);
    IF EXISTS (
        SELECT 1 FROM blocked_users
        WHERE (blocker_id = NEW.user_low_id AND blocked_id = NEW.user_high_id)
           OR (blocker_id = NEW.user_high_id AND blocked_id = NEW.user_low_id)
    ) THEN
        RAISE EXCEPTION 'Blocked users cannot be friends'
            USING ERRCODE = '23514';
    END IF;
    RETURN NEW;
END
$$;

CREATE OR REPLACE FUNCTION setry_apply_block()
RETURNS TRIGGER
LANGUAGE plpgsql
AS $$
BEGIN
    PERFORM setry_lock_social_pair(NEW.blocker_id, NEW.blocked_id);

    DELETE FROM friendships
    WHERE user_low_id = LEAST(NEW.blocker_id, NEW.blocked_id)
      AND user_high_id = GREATEST(NEW.blocker_id, NEW.blocked_id);

    UPDATE friend_requests
    SET status = 'CANCELLED', resolved_at = now()
    WHERE pair_low_id = LEAST(NEW.blocker_id, NEW.blocked_id)
      AND pair_high_id = GREATEST(NEW.blocker_id, NEW.blocked_id)
      AND status = 'PENDING';

    RETURN NEW;
END
$$;

DROP TRIGGER IF EXISTS trg_prepare_friend_request ON friend_requests;
CREATE TRIGGER trg_prepare_friend_request
    BEFORE INSERT OR UPDATE ON friend_requests
    FOR EACH ROW EXECUTE FUNCTION setry_prepare_friend_request();

DROP TRIGGER IF EXISTS trg_guard_friendship ON friendships;
CREATE TRIGGER trg_guard_friendship
    BEFORE INSERT OR UPDATE ON friendships
    FOR EACH ROW EXECUTE FUNCTION setry_guard_friendship();

DROP TRIGGER IF EXISTS trg_apply_block ON blocked_users;
CREATE TRIGGER trg_apply_block
    BEFORE INSERT OR UPDATE ON blocked_users
    FOR EACH ROW EXECUTE FUNCTION setry_apply_block();

CREATE TABLE IF NOT EXISTS friend_invites (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    inviter_id UUID NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    token_hash BYTEA NOT NULL UNIQUE CHECK (octet_length(token_hash) = 32),
    state TEXT NOT NULL DEFAULT 'ACTIVE'
        CHECK (state IN ('ACTIVE', 'ACCEPTED', 'DECLINED', 'EXPIRED')),
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    expires_at TIMESTAMPTZ NOT NULL DEFAULT (now() + interval '30 days'),
    consumed_at TIMESTAMPTZ,
    accepted_by_user_id UUID REFERENCES users(id) ON DELETE SET NULL,
    declined_by_user_id UUID REFERENCES users(id) ON DELETE SET NULL,
    CHECK (expires_at = created_at + interval '30 days'),
    CHECK (
        (state = 'ACTIVE' AND consumed_at IS NULL AND accepted_by_user_id IS NULL AND declined_by_user_id IS NULL) OR
        (state = 'ACCEPTED' AND consumed_at IS NOT NULL AND accepted_by_user_id IS NOT NULL AND declined_by_user_id IS NULL) OR
        (state = 'DECLINED' AND consumed_at IS NOT NULL AND accepted_by_user_id IS NULL AND declined_by_user_id IS NOT NULL) OR
        (state = 'EXPIRED' AND accepted_by_user_id IS NULL AND declined_by_user_id IS NULL)
    )
);

CREATE INDEX IF NOT EXISTS idx_friend_invites_inviter_page
    ON friend_invites(inviter_id, created_at DESC, id DESC);
CREATE INDEX IF NOT EXISTS idx_friend_invites_expiry_cleanup
    ON friend_invites(expires_at, id)
    WHERE state = 'ACTIVE';

CREATE TABLE IF NOT EXISTS friend_usage (
    owner_user_id UUID NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    friend_user_id UUID NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    last_used_at TIMESTAMPTZ NOT NULL,
    PRIMARY KEY (owner_user_id, friend_user_id),
    CHECK (owner_user_id <> friend_user_id)
);

CREATE INDEX IF NOT EXISTS idx_friend_usage_recent
    ON friend_usage(owner_user_id, last_used_at DESC, friend_user_id DESC);

-- Upgrade the generic reliability records without invalidating existing account
-- mutations. IN_PROGRESS rows intentionally have no response until committed.
ALTER TABLE idempotency_records ADD COLUMN IF NOT EXISTS record_state TEXT NOT NULL DEFAULT 'COMPLETED';
ALTER TABLE idempotency_records ADD COLUMN IF NOT EXISTS updated_at TIMESTAMPTZ NOT NULL DEFAULT now();
ALTER TABLE idempotency_records ALTER COLUMN response_status DROP NOT NULL;
ALTER TABLE idempotency_records ALTER COLUMN response_json DROP NOT NULL;

DO $$
BEGIN
    IF NOT EXISTS (
        SELECT 1 FROM pg_constraint
        WHERE conrelid = 'idempotency_records'::regclass
          AND conname = 'ck_idempotency_record_state'
    ) THEN
        ALTER TABLE idempotency_records
            ADD CONSTRAINT ck_idempotency_record_state CHECK (
                (record_state = 'IN_PROGRESS' AND response_status IS NULL AND response_json IS NULL) OR
                (record_state = 'COMPLETED' AND response_status BETWEEN 100 AND 599 AND response_json IS NOT NULL)
            );
    END IF;
END
$$;

CREATE INDEX IF NOT EXISTS idx_idempotency_records_cleanup
    ON idempotency_records(expires_at, user_id)
    WHERE expires_at IS NOT NULL;

ALTER TABLE outbox_events ADD COLUMN IF NOT EXISTS actor_user_id UUID REFERENCES users(id) ON DELETE SET NULL;
ALTER TABLE outbox_events ADD COLUMN IF NOT EXISTS event_version INTEGER NOT NULL DEFAULT 1;
ALTER TABLE outbox_events ADD COLUMN IF NOT EXISTS dedupe_key TEXT;
ALTER TABLE outbox_events ADD COLUMN IF NOT EXISTS attempt_count INTEGER NOT NULL DEFAULT 0;
ALTER TABLE outbox_events ADD COLUMN IF NOT EXISTS next_attempt_at TIMESTAMPTZ NOT NULL DEFAULT now();
ALTER TABLE outbox_events ADD COLUMN IF NOT EXISTS published_at TIMESTAMPTZ;
UPDATE outbox_events SET published_at = processed_at
WHERE processed_at IS NOT NULL AND published_at IS NULL;

CREATE UNIQUE INDEX IF NOT EXISTS uq_outbox_events_dedupe_key
    ON outbox_events(dedupe_key)
    WHERE dedupe_key IS NOT NULL;
CREATE INDEX IF NOT EXISTS idx_outbox_events_pending_delivery
    ON outbox_events(next_attempt_at, created_at, id)
    WHERE published_at IS NULL;

-- Evolve the early account_expenses table into the authoritative v2 snapshot
-- store. Legacy rows receive conservative derived values and remain readable.
ALTER TABLE account_expenses ADD COLUMN IF NOT EXISTS currency CHAR(3);
ALTER TABLE account_expenses ADD COLUMN IF NOT EXISTS total_minor BIGINT;
ALTER TABLE account_expenses ADD COLUMN IF NOT EXISTS transaction_date DATE;
ALTER TABLE account_expenses ADD COLUMN IF NOT EXISTS state TEXT NOT NULL DEFAULT 'ACTIVE';
ALTER TABLE account_expenses ADD COLUMN IF NOT EXISTS version BIGINT NOT NULL DEFAULT 1;
ALTER TABLE account_expenses ADD COLUMN IF NOT EXISTS snapshot_schema_version INTEGER;
ALTER TABLE account_expenses ADD COLUMN IF NOT EXISTS updated_at TIMESTAMPTZ NOT NULL DEFAULT now();
ALTER TABLE account_expenses ADD COLUMN IF NOT EXISTS deleted_at TIMESTAMPTZ;

UPDATE account_expenses
SET currency = CASE
        WHEN upper(payload ->> 'currency') ~ '^[A-Z]{3}$' THEN upper(payload ->> 'currency')
        ELSE 'USD'
    END,
    total_minor = CASE
        WHEN COALESCE(payload -> 'summary' ->> 'totalMinor', payload ->> 'totalMinor') ~ '^[0-9]+$'
            THEN COALESCE(payload -> 'summary' ->> 'totalMinor', payload ->> 'totalMinor')::BIGINT
        ELSE 0
    END,
    snapshot_schema_version = CASE
        WHEN payload ->> 'schemaVersion' ~ '^[1-9][0-9]*$' THEN (payload ->> 'schemaVersion')::INTEGER
        ELSE 1
    END
WHERE currency IS NULL OR total_minor IS NULL OR snapshot_schema_version IS NULL;

ALTER TABLE account_expenses ALTER COLUMN currency SET NOT NULL;
ALTER TABLE account_expenses ALTER COLUMN total_minor SET NOT NULL;
ALTER TABLE account_expenses ALTER COLUMN snapshot_schema_version SET NOT NULL;

DO $$
BEGIN
    IF NOT EXISTS (
        SELECT 1 FROM pg_constraint
        WHERE conrelid = 'account_expenses'::regclass
          AND conname = 'ck_account_expenses_state'
    ) THEN
        ALTER TABLE account_expenses
            ADD CONSTRAINT ck_account_expenses_state CHECK (
                state IN ('ACTIVE', 'DELETED') AND
                ((state = 'ACTIVE' AND deleted_at IS NULL) OR (state = 'DELETED' AND deleted_at IS NOT NULL))
            );
    END IF;
    IF NOT EXISTS (
        SELECT 1 FROM pg_constraint
        WHERE conrelid = 'account_expenses'::regclass
          AND conname = 'ck_account_expenses_money'
    ) THEN
        ALTER TABLE account_expenses
            ADD CONSTRAINT ck_account_expenses_money CHECK (
                currency ~ '^[A-Z]{3}$' AND total_minor >= 0 AND
                version > 0 AND snapshot_schema_version > 0
            );
    END IF;
END
$$;

CREATE INDEX IF NOT EXISTS idx_account_expenses_owner_history
    ON account_expenses(owner_user_id, created_at DESC, id DESC)
    WHERE state = 'ACTIVE';

CREATE TABLE IF NOT EXISTS expense_participants (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    expense_id UUID NOT NULL REFERENCES account_expenses(id) ON DELETE CASCADE,
    participant_ref TEXT NOT NULL CHECK (length(btrim(participant_ref)) BETWEEN 1 AND 128),
    linked_user_id UUID REFERENCES users(id) ON DELETE SET NULL,
    display_name_snapshot TEXT NOT NULL CHECK (length(btrim(display_name_snapshot)) BETWEEN 1 AND 120),
    source TEXT NOT NULL CHECK (
        source IN ('SELF', 'FRIEND', 'REGISTERED_GUEST', 'SAVED_LOCAL_NAME', 'MANUAL_GUEST')
    ),
    creation_order INTEGER NOT NULL CHECK (creation_order >= 0),
    paid_minor BIGINT NOT NULL DEFAULT 0 CHECK (paid_minor >= 0),
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    UNIQUE (expense_id, participant_ref),
    UNIQUE (expense_id, creation_order),
    CHECK (
        (source = 'SELF' AND linked_user_id IS NOT NULL) OR
        source = 'FRIEND' OR
        (source IN ('REGISTERED_GUEST', 'SAVED_LOCAL_NAME', 'MANUAL_GUEST') AND linked_user_id IS NULL)
    )
);

CREATE UNIQUE INDEX IF NOT EXISTS uq_expense_participants_linked_user
    ON expense_participants(expense_id, linked_user_id)
    WHERE linked_user_id IS NOT NULL;
CREATE INDEX IF NOT EXISTS idx_expense_participants_user
    ON expense_participants(linked_user_id, expense_id)
    WHERE linked_user_id IS NOT NULL;

CREATE OR REPLACE FUNCTION setry_validate_expense_participant()
RETURNS TRIGGER
LANGUAGE plpgsql
AS $$
DECLARE
    expense_owner_id UUID;
BEGIN
    IF TG_OP = 'UPDATE' THEN
        -- Preserve finalized participant snapshots. The sole allowed mutation is
        -- the FK-driven identity removal when a linked account is physically
        -- deleted; display name and source remain historical snapshots.
        IF OLD.linked_user_id IS NOT NULL AND NEW.linked_user_id IS NULL AND
           NEW.expense_id IS NOT DISTINCT FROM OLD.expense_id AND
           NEW.participant_ref IS NOT DISTINCT FROM OLD.participant_ref AND
           NEW.display_name_snapshot IS NOT DISTINCT FROM OLD.display_name_snapshot AND
           NEW.source IS NOT DISTINCT FROM OLD.source AND
           NEW.creation_order IS NOT DISTINCT FROM OLD.creation_order AND
           NEW.paid_minor IS NOT DISTINCT FROM OLD.paid_minor AND
           NEW.created_at IS NOT DISTINCT FROM OLD.created_at THEN
            RETURN NEW;
        END IF;
        RAISE EXCEPTION 'Finalized expense participants are immutable'
            USING ERRCODE = '23514';
    END IF;

    SELECT owner_user_id INTO expense_owner_id
    FROM account_expenses
    WHERE id = NEW.expense_id;

    IF expense_owner_id IS NULL THEN
        RAISE EXCEPTION 'Expense owner was not found'
            USING ERRCODE = '23503';
    END IF;

    IF NEW.source = 'SELF' THEN
        IF NEW.linked_user_id IS DISTINCT FROM expense_owner_id THEN
            RAISE EXCEPTION 'SELF participant must link to the expense owner'
                USING ERRCODE = '23514';
        END IF;
    ELSIF NEW.source = 'FRIEND' THEN
        IF NEW.linked_user_id IS NULL OR NEW.linked_user_id = expense_owner_id THEN
            RAISE EXCEPTION 'FRIEND participant requires a distinct linked user'
                USING ERRCODE = '23514';
        END IF;

        PERFORM setry_lock_social_pair(expense_owner_id, NEW.linked_user_id);
        IF NOT EXISTS (
            SELECT 1
            FROM friendships f
            JOIN users owner_user ON owner_user.id = expense_owner_id
            JOIN users friend_user ON friend_user.id = NEW.linked_user_id
            WHERE f.user_low_id = LEAST(expense_owner_id, NEW.linked_user_id)
              AND f.user_high_id = GREATEST(expense_owner_id, NEW.linked_user_id)
              AND owner_user.status = 'ACTIVE'
              AND friend_user.status = 'ACTIVE'
        ) OR EXISTS (
            SELECT 1 FROM blocked_users
            WHERE (blocker_id = expense_owner_id AND blocked_id = NEW.linked_user_id)
               OR (blocker_id = NEW.linked_user_id AND blocked_id = expense_owner_id)
        ) THEN
            RAISE EXCEPTION 'Linked participant is not an active mutual friend'
                USING ERRCODE = '23514';
        END IF;
    END IF;

    RETURN NEW;
END
$$;

CREATE OR REPLACE FUNCTION setry_record_friend_usage()
RETURNS TRIGGER
LANGUAGE plpgsql
AS $$
BEGIN
    IF NEW.source = 'FRIEND' AND NEW.linked_user_id IS NOT NULL THEN
        INSERT INTO friend_usage (owner_user_id, friend_user_id, last_used_at)
        SELECT owner_user_id, NEW.linked_user_id, created_at
        FROM account_expenses
        WHERE id = NEW.expense_id
        ON CONFLICT (owner_user_id, friend_user_id)
        DO UPDATE SET last_used_at = GREATEST(
            friend_usage.last_used_at,
            EXCLUDED.last_used_at
        );
    END IF;
    RETURN NEW;
END
$$;

DROP TRIGGER IF EXISTS trg_validate_expense_participant ON expense_participants;
CREATE TRIGGER trg_validate_expense_participant
    BEFORE INSERT OR UPDATE ON expense_participants
    FOR EACH ROW EXECUTE FUNCTION setry_validate_expense_participant();

DROP TRIGGER IF EXISTS trg_record_friend_usage ON expense_participants;
CREATE TRIGGER trg_record_friend_usage
    AFTER INSERT ON expense_participants
    FOR EACH ROW EXECUTE FUNCTION setry_record_friend_usage();

CREATE OR REPLACE FUNCTION setry_prevent_expense_snapshot_mutation()
RETURNS TRIGGER
LANGUAGE plpgsql
AS $$
BEGIN
    IF NEW.owner_user_id IS DISTINCT FROM OLD.owner_user_id OR
       NEW.legacy_expense_id IS DISTINCT FROM OLD.legacy_expense_id OR
       NEW.share_id IS DISTINCT FROM OLD.share_id OR
       NEW.title IS DISTINCT FROM OLD.title OR
       NEW.currency IS DISTINCT FROM OLD.currency OR
       NEW.total_minor IS DISTINCT FROM OLD.total_minor OR
       NEW.transaction_date IS DISTINCT FROM OLD.transaction_date OR
       NEW.snapshot_schema_version IS DISTINCT FROM OLD.snapshot_schema_version OR
       NEW.payload IS DISTINCT FROM OLD.payload THEN
        RAISE EXCEPTION 'Finalized expense snapshots are immutable'
            USING ERRCODE = '23514';
    END IF;
    RETURN NEW;
END
$$;

DROP TRIGGER IF EXISTS trg_prevent_expense_snapshot_mutation ON account_expenses;
CREATE TRIGGER trg_prevent_expense_snapshot_mutation
    BEFORE UPDATE ON account_expenses
    FOR EACH ROW EXECUTE FUNCTION setry_prevent_expense_snapshot_mutation();

-- The runtime role is provisioned per environment. Keep CI and disposable
-- databases portable by applying grants only when the role exists.
DO $$
BEGIN
    IF EXISTS (SELECT 1 FROM pg_roles WHERE rolname = 'setry_dev_worker') THEN
        GRANT SELECT, INSERT, UPDATE, DELETE ON friend_requests, friendships,
            blocked_users, friend_invites, friend_usage, expense_participants
            TO setry_dev_worker;
        GRANT EXECUTE ON FUNCTION setry_lock_social_pair(UUID, UUID) TO setry_dev_worker;
    END IF;
END
$$;
