-- Redesign v2 Phase 3: balances between friends, recorded payments, exchange rates for
-- converted totals, opt-in contacts discovery, and push devices.
-- Forward-only and safe to re-run (IF NOT EXISTS and catalog checks).

-- 1. Each person's share, so balances are computed in SQL without reading JSON payloads.
ALTER TABLE expense_participants ADD COLUMN IF NOT EXISTS share_minor BIGINT;

DO $$
BEGIN
    IF NOT EXISTS (
        SELECT 1 FROM pg_constraint
        WHERE conrelid = 'expense_participants'::regclass
          AND conname = 'ck_expense_participants_share_minor'
    ) THEN
        ALTER TABLE expense_participants ADD CONSTRAINT ck_expense_participants_share_minor
            CHECK (share_minor IS NULL OR share_minor >= 0);
    END IF;
END
$$;

-- Participants stay immutable. Two updates are allowed: the FK-driven identity removal when a
-- linked account is deleted (unchanged from 0003), and filling share_minor once from NULL.
CREATE OR REPLACE FUNCTION setry_validate_expense_participant()
RETURNS TRIGGER
LANGUAGE plpgsql
AS $$
DECLARE
    expense_owner_id UUID;
BEGIN
    IF TG_OP = 'UPDATE' THEN
        IF NEW.expense_id IS NOT DISTINCT FROM OLD.expense_id AND
           NEW.participant_ref IS NOT DISTINCT FROM OLD.participant_ref AND
           NEW.display_name_snapshot IS NOT DISTINCT FROM OLD.display_name_snapshot AND
           NEW.source IS NOT DISTINCT FROM OLD.source AND
           NEW.creation_order IS NOT DISTINCT FROM OLD.creation_order AND
           NEW.paid_minor IS NOT DISTINCT FROM OLD.paid_minor AND
           NEW.created_at IS NOT DISTINCT FROM OLD.created_at THEN
            IF OLD.linked_user_id IS NOT NULL AND NEW.linked_user_id IS NULL AND
               NEW.share_minor IS NOT DISTINCT FROM OLD.share_minor THEN
                RETURN NEW;
            END IF;
            IF OLD.share_minor IS NULL AND NEW.share_minor IS NOT NULL AND
               NEW.linked_user_id IS NOT DISTINCT FROM OLD.linked_user_id THEN
                RETURN NEW;
            END IF;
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

-- Backfill shares from the immutable saved summaries.
UPDATE expense_participants ep
SET share_minor = (summary ->> 'shareMinor')::bigint
FROM account_expenses e,
     jsonb_array_elements(COALESCE(e.payload -> 'summary' -> 'participantSummaries', '[]'::jsonb)) summary
WHERE ep.expense_id = e.id
  AND ep.share_minor IS NULL
  AND summary ->> 'participantId' = ep.participant_ref
  AND (summary ->> 'shareMinor') ~ '^[0-9]+$';

CREATE INDEX IF NOT EXISTS idx_expense_participants_linked_user
    ON expense_participants(linked_user_id, expense_id)
    WHERE linked_user_id IS NOT NULL;

-- 2. Payments recorded between two people. No money moves through Setry; rows are never
-- deleted, and undo or "Not received" only change the status.
CREATE TABLE IF NOT EXISTS payments (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    from_user_id UUID NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    to_user_id UUID NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    pair_low_id UUID GENERATED ALWAYS AS (LEAST(from_user_id, to_user_id)) STORED,
    pair_high_id UUID GENERATED ALWAYS AS (GREATEST(from_user_id, to_user_id)) STORED,
    recorded_by_user_id UUID NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    amount_minor BIGINT NOT NULL CHECK (amount_minor > 0),
    currency CHAR(3) NOT NULL CHECK (currency ~ '^[A-Z]{3}$'),
    method TEXT NOT NULL CHECK (method IN ('CASH', 'BANK_TRANSFER')),
    status TEXT NOT NULL DEFAULT 'RECORDED'
        CHECK (status IN ('RECORDED', 'CONFIRMED', 'UNDONE', 'NOT_RECEIVED')),
    -- The rate used to show this payment in the recorder's default currency, frozen at record time.
    display_currency CHAR(3) CHECK (display_currency IS NULL OR display_currency ~ '^[A-Z]{3}$'),
    display_rate_scaled BIGINT CHECK (display_rate_scaled IS NULL OR display_rate_scaled > 0),
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    resolved_at TIMESTAMPTZ,
    CHECK (from_user_id <> to_user_id),
    CHECK (recorded_by_user_id IN (from_user_id, to_user_id)),
    CHECK ((display_currency IS NULL) = (display_rate_scaled IS NULL)),
    CHECK ((status = 'RECORDED') = (resolved_at IS NULL))
);

CREATE INDEX IF NOT EXISTS idx_payments_pair
    ON payments(pair_low_id, pair_high_id, created_at DESC, id DESC);
CREATE INDEX IF NOT EXISTS idx_payments_to_user
    ON payments(to_user_id, created_at DESC, id DESC);

CREATE OR REPLACE FUNCTION setry_guard_payment()
RETURNS TRIGGER
LANGUAGE plpgsql
AS $$
BEGIN
    IF NEW.from_user_id IS DISTINCT FROM OLD.from_user_id OR
       NEW.to_user_id IS DISTINCT FROM OLD.to_user_id OR
       NEW.recorded_by_user_id IS DISTINCT FROM OLD.recorded_by_user_id OR
       NEW.amount_minor IS DISTINCT FROM OLD.amount_minor OR
       NEW.currency IS DISTINCT FROM OLD.currency OR
       NEW.method IS DISTINCT FROM OLD.method OR
       NEW.display_currency IS DISTINCT FROM OLD.display_currency OR
       NEW.display_rate_scaled IS DISTINCT FROM OLD.display_rate_scaled OR
       NEW.created_at IS DISTINCT FROM OLD.created_at THEN
        RAISE EXCEPTION 'Recorded payments are immutable'
            USING ERRCODE = '23514';
    END IF;
    -- Recorded can become confirmed, undone, or not received; confirmed is final;
    -- undone and not received are final.
    IF NEW.status IS DISTINCT FROM OLD.status AND NOT (
        OLD.status = 'RECORDED' AND NEW.status IN ('CONFIRMED', 'UNDONE', 'NOT_RECEIVED')
    ) THEN
        RAISE EXCEPTION 'Payment status change is not allowed'
            USING ERRCODE = '23514';
    END IF;
    NEW.updated_at := now();
    IF NEW.status <> 'RECORDED' AND NEW.resolved_at IS NULL THEN
        NEW.resolved_at := now();
    END IF;
    RETURN NEW;
END
$$;

DROP TRIGGER IF EXISTS trg_guard_payment ON payments;
CREATE TRIGGER trg_guard_payment
    BEFORE UPDATE ON payments
    FOR EACH ROW EXECUTE FUNCTION setry_guard_payment();

-- 3. Daily exchange rates for converted totals (display only). Rates are fixed-point integers:
-- rate_scaled = rate × 10^9 units of quote currency per one unit of base currency.
CREATE TABLE IF NOT EXISTS exchange_rates (
    base_currency CHAR(3) NOT NULL CHECK (base_currency ~ '^[A-Z]{3}$'),
    quote_currency CHAR(3) NOT NULL CHECK (quote_currency ~ '^[A-Z]{3}$'),
    rate_date DATE NOT NULL,
    rate_scaled BIGINT NOT NULL CHECK (rate_scaled > 0),
    source TEXT NOT NULL CHECK (length(source) BETWEEN 1 AND 64),
    fetched_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    PRIMARY KEY (base_currency, quote_currency, rate_date)
);

CREATE INDEX IF NOT EXISTS idx_exchange_rates_latest
    ON exchange_rates(base_currency, rate_date DESC);

-- 4. Opt-in contacts discovery. Only a keyed digest of the verified email is stored; contact
-- details sent by the app are compared in memory and never stored.
CREATE TABLE IF NOT EXISTS contact_discovery (
    user_id UUID PRIMARY KEY REFERENCES users(id) ON DELETE CASCADE,
    email_digest TEXT NOT NULL CHECK (email_digest ~ '^[0-9a-f]{64}$'),
    enabled_at TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE INDEX IF NOT EXISTS idx_contact_discovery_digest
    ON contact_discovery(email_digest);

-- 5. Push devices (Firebase Cloud Messaging). Removed on sign-out and account deletion.
CREATE TABLE IF NOT EXISTS push_devices (
    id UUID PRIMARY KEY,
    user_id UUID NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    fcm_token TEXT NOT NULL UNIQUE CHECK (length(fcm_token) BETWEEN 1 AND 4096),
    platform TEXT NOT NULL DEFAULT 'ANDROID' CHECK (platform IN ('ANDROID')),
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    last_seen_at TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE INDEX IF NOT EXISTS idx_push_devices_user ON push_devices(user_id);

-- 6. Activity notes for payments and reminders.
DO $$
DECLARE
    constraint_name TEXT;
BEGIN
    SELECT conname INTO constraint_name
    FROM pg_constraint
    WHERE conrelid = 'activity_events'::regclass
      AND contype = 'c'
      AND pg_get_constraintdef(oid) LIKE '%event_type%';
    IF constraint_name IS NOT NULL AND constraint_name <> 'ck_activity_events_event_type' THEN
        EXECUTE format('ALTER TABLE activity_events DROP CONSTRAINT %I', constraint_name);
    END IF;
    IF NOT EXISTS (
        SELECT 1 FROM pg_constraint
        WHERE conrelid = 'activity_events'::regclass AND conname = 'ck_activity_events_event_type'
    ) THEN
        ALTER TABLE activity_events ADD CONSTRAINT ck_activity_events_event_type CHECK (
            event_type IN (
                'EXPENSE_CREATED', 'FRIEND_REQUEST_RECEIVED', 'FRIENDSHIP_CREATED',
                'PAYMENT_RECORDED', 'PAYMENT_CONFIRMED', 'PAYMENT_UNDONE',
                'PAYMENT_NOT_RECEIVED', 'REMINDER_RECEIVED'
            )
        );
    END IF;
END
$$;

-- The runtime role is provisioned per environment; grant only when it exists.
DO $$
BEGIN
    IF EXISTS (SELECT 1 FROM pg_roles WHERE rolname = 'setry_dev_worker') THEN
        GRANT SELECT, INSERT, UPDATE ON payments TO setry_dev_worker;
        GRANT SELECT, INSERT, UPDATE, DELETE ON exchange_rates, contact_discovery, push_devices
            TO setry_dev_worker;
    END IF;
END
$$;
