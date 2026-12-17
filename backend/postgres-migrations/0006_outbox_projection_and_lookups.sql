-- Hardening from docs/BACKEND_RELIABILITY_REVIEW.md (F1, F2, F7). Forward-only, safe to re-run.
-- On a live database with real data, build these indexes CONCURRENTLY from the migration job.

-- F1: mark projected outbox rows so the pending set is a small partial index, not an anti-join
-- over the whole outbox.
ALTER TABLE outbox_events ADD COLUMN IF NOT EXISTS activity_projected_at TIMESTAMPTZ;

UPDATE outbox_events o
SET activity_projected_at = r.projected_at
FROM activity_projection_receipts r
WHERE r.outbox_event_id = o.id AND o.activity_projected_at IS NULL;

DROP INDEX IF EXISTS idx_outbox_activity_pending;
CREATE INDEX idx_outbox_activity_pending
    ON outbox_events (created_at, id)
    WHERE activity_projected_at IS NULL
      AND event_type IN (
          'EXPENSE_CREATED', 'FRIEND_REQUEST_CREATED', 'FRIENDSHIP_CREATED',
          'PAYMENT_RECORDED', 'PAYMENT_CONFIRMED', 'PAYMENT_UNDONE', 'PAYMENT_NOT_RECEIVED'
      );

-- F7: account erasure and FK cascades.
CREATE INDEX IF NOT EXISTS idx_outbox_events_aggregate ON outbox_events (aggregate_id);
CREATE INDEX IF NOT EXISTS idx_outbox_events_actor ON outbox_events (actor_user_id)
    WHERE actor_user_id IS NOT NULL;
CREATE INDEX IF NOT EXISTS idx_activity_events_source_outbox ON activity_events (source_outbox_id)
    WHERE source_outbox_id IS NOT NULL;

-- F2: the expense detail route also accepts the ID returned by a save (legacy_expense_id).
CREATE UNIQUE INDEX IF NOT EXISTS uq_account_expenses_legacy_id ON account_expenses (legacy_expense_id);
