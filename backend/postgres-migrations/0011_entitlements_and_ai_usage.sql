-- Phase 7a: who has PRO, and how much paid AI each person used this month.
-- Forward-only and safe to re-run.

-- The Worker's own record of PRO. RevenueCat webhooks keep it current from Phase 7e; until then
-- rows are written by hand (backend/scripts/set-pro.sh) for testing.
CREATE TABLE IF NOT EXISTS entitlements (
    user_id UUID NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    entitlement_key TEXT NOT NULL CHECK (entitlement_key IN ('pro')),
    status TEXT NOT NULL CHECK (status IN ('ACTIVE', 'EXPIRED')),
    source TEXT NOT NULL CHECK (source IN ('MANUAL', 'REVENUECAT')),
    product_id TEXT,
    -- NULL means no end date (a manual grant).
    expires_at TIMESTAMPTZ,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    PRIMARY KEY (user_id, entitlement_key)
);

-- One row per Describe it session (the app's sessionId) in a UTC calendar month. A new session
-- uses one of the free monthly uses; its clarification calls reuse the row and cost nothing more,
-- up to call_count's cap.
CREATE TABLE IF NOT EXISTS ai_usage_sessions (
    user_id UUID NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    operation TEXT NOT NULL CHECK (operation IN ('DESCRIBE')),
    period_start DATE NOT NULL,
    session_key TEXT NOT NULL,
    call_count INTEGER NOT NULL DEFAULT 1 CHECK (call_count >= 0),
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    PRIMARY KEY (user_id, operation, period_start, session_key)
);

CREATE INDEX IF NOT EXISTS ai_usage_sessions_period_idx ON ai_usage_sessions (period_start);
