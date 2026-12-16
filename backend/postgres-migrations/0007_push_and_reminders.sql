-- Redesign v2 Phase 3g: push notifications from the outbox, and payment reminders.
-- Forward-only, safe to re-run.

-- Push delivery marker. A row is claimed by setting it before the send (at most once: a lost
-- notification is better than a duplicate one), so the pending set stays a small partial index.
ALTER TABLE outbox_events ADD COLUMN IF NOT EXISTS push_claimed_at TIMESTAMPTZ;

-- Rows written before this migration are history, not news: never push them.
UPDATE outbox_events
SET push_claimed_at = created_at
WHERE push_claimed_at IS NULL
  AND event_type IN ('PAYMENT_RECORDED', 'PAYMENT_NOT_RECEIVED');

CREATE INDEX IF NOT EXISTS idx_outbox_push_pending
    ON outbox_events (created_at, id)
    WHERE push_claimed_at IS NULL
      AND event_type IN ('PAYMENT_RECORDED', 'PAYMENT_NOT_RECEIVED', 'PAYMENT_REMINDER');

-- A reminder is a push to a friend who owes the sender. Never automatic; at most one per
-- sender and friend per 24 hours (enforced by the route under the pair lock).
CREATE TABLE IF NOT EXISTS payment_reminders (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    from_user_id UUID NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    to_user_id UUID NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    CHECK (from_user_id <> to_user_id)
);

CREATE INDEX IF NOT EXISTS idx_payment_reminders_pair
    ON payment_reminders (from_user_id, to_user_id, created_at DESC);
CREATE INDEX IF NOT EXISTS idx_payment_reminders_to ON payment_reminders (to_user_id);

DO $$
BEGIN
    IF EXISTS (SELECT 1 FROM pg_roles WHERE rolname = 'setry_dev_worker') THEN
        GRANT SELECT, INSERT, DELETE ON payment_reminders TO setry_dev_worker;
    END IF;
END
$$;
