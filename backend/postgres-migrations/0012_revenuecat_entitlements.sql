-- Phase 7e: PRO bought through Google Play, kept current by RevenueCat webhooks.
-- Forward-only and safe to re-run.

-- A manual grant (backend/scripts/set-pro.sh) and a store purchase are separate rows, so turning
-- a manual grant off never hides a purchase and a store event never overwrites a manual grant.
-- Someone has PRO while any of their rows is active.
ALTER TABLE entitlements DROP CONSTRAINT IF EXISTS entitlements_pkey;
ALTER TABLE entitlements ADD CONSTRAINT entitlements_pkey PRIMARY KEY (user_id, entitlement_key, source);

-- When RevenueCat produced the event behind this row: an older event arriving late never undoes
-- a newer one.
ALTER TABLE entitlements ADD COLUMN IF NOT EXISTS event_at TIMESTAMPTZ;

-- RevenueCat retries a webhook until it gets a 200, so each event id is applied once. Only the id
-- and when it arrived are kept, nothing about the purchase or the person.
CREATE TABLE IF NOT EXISTS revenuecat_events (
    event_id TEXT PRIMARY KEY,
    received_at TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE INDEX IF NOT EXISTS revenuecat_events_received_at_idx ON revenuecat_events (received_at);

-- The Worker's runtime role reads and writes the Phase 7 tables (0011 and this file). Refunds
-- delete a Describe it use and a failed webhook releases its event id, hence DELETE.
DO $$
BEGIN
    IF EXISTS (SELECT 1 FROM pg_roles WHERE rolname = 'setry_dev_worker') THEN
        GRANT SELECT, INSERT, UPDATE ON entitlements TO setry_dev_worker;
        GRANT SELECT, INSERT, UPDATE, DELETE ON ai_usage_sessions, revenuecat_events TO setry_dev_worker;
    END IF;
END
$$;
