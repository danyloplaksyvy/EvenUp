-- Setry Activity feed, read watermarks, and Google-avatar synchronization state.

CREATE TABLE IF NOT EXISTS activity_events (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    dedupe_key TEXT NOT NULL UNIQUE,
    source_outbox_id UUID REFERENCES outbox_events(id) ON DELETE SET NULL,
    audience_user_id UUID NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    actor_user_id UUID REFERENCES users(id) ON DELETE SET NULL,
    event_type TEXT NOT NULL CHECK (
        event_type IN ('EXPENSE_CREATED', 'FRIEND_REQUEST_RECEIVED', 'FRIENDSHIP_CREATED')
    ),
    aggregate_id UUID NOT NULL,
    occurred_at TIMESTAMPTZ NOT NULL,
    projected_at TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE INDEX IF NOT EXISTS idx_activity_events_feed
    ON activity_events(audience_user_id, projected_at DESC, id DESC);

CREATE TABLE IF NOT EXISTS activity_projection_receipts (
    outbox_event_id UUID PRIMARY KEY REFERENCES outbox_events(id) ON DELETE CASCADE,
    projected_at TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE TABLE IF NOT EXISTS activity_feed_state (
    user_id UUID PRIMARY KEY REFERENCES users(id) ON DELETE CASCADE,
    seen_projected_at TIMESTAMPTZ,
    seen_event_id UUID,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    CHECK ((seen_projected_at IS NULL) = (seen_event_id IS NULL))
);

-- Backfill immutable authenticated expenses for owners and linked participants.
INSERT INTO activity_events (
    dedupe_key, audience_user_id, actor_user_id, event_type, aggregate_id, occurred_at, projected_at
)
SELECT 'backfill:expense:' || e.id::text || ':' || audience.user_id::text,
       audience.user_id, e.owner_user_id, 'EXPENSE_CREATED', e.id, e.created_at, e.created_at
FROM account_expenses e
CROSS JOIN LATERAL (
    SELECT e.owner_user_id AS user_id
    UNION
    SELECT ep.linked_user_id FROM expense_participants ep
    WHERE ep.expense_id = e.id AND ep.linked_user_id IS NOT NULL
) audience
WHERE e.state = 'ACTIVE'
ON CONFLICT (dedupe_key) DO NOTHING;

-- Only still-recoverable incoming requests are useful Activity targets.
INSERT INTO activity_events (
    dedupe_key, audience_user_id, actor_user_id, event_type, aggregate_id, occurred_at, projected_at
)
SELECT 'backfill:request:' || r.id::text || ':' || r.recipient_id::text,
       r.recipient_id, r.requester_id, 'FRIEND_REQUEST_RECEIVED', r.id, r.created_at, r.created_at
FROM friend_requests r
WHERE r.status = 'PENDING' AND r.expires_at > now()
ON CONFLICT (dedupe_key) DO NOTHING;

INSERT INTO activity_events (
    dedupe_key, audience_user_id, actor_user_id, event_type, aggregate_id, occurred_at, projected_at
)
SELECT 'backfill:friendship:' || f.user_low_id::text || ':' || f.user_high_id::text || ':' || audience.user_id::text,
       audience.user_id,
       CASE WHEN audience.user_id = f.user_low_id THEN f.user_high_id ELSE f.user_low_id END,
       'FRIENDSHIP_CREATED', COALESCE(f.created_by_request_id, f.user_low_id), f.created_at, f.created_at
FROM friendships f
CROSS JOIN LATERAL (VALUES (f.user_low_id), (f.user_high_id)) audience(user_id)
ON CONFLICT (dedupe_key) DO NOTHING;

-- Existing activity starts read. New events projected after this migration remain unread.
INSERT INTO activity_feed_state (user_id, seen_projected_at, seen_event_id)
SELECT u.id, latest.projected_at, latest.id
FROM users u
LEFT JOIN LATERAL (
    SELECT e.projected_at, e.id
    FROM activity_events e
    WHERE e.audience_user_id = u.id
    ORDER BY e.projected_at DESC, e.id DESC
    LIMIT 1
) latest ON true
WHERE latest.id IS NOT NULL
ON CONFLICT (user_id) DO NOTHING;

ALTER TABLE profiles
    ADD COLUMN IF NOT EXISTS google_avatar_sync_enabled BOOLEAN NOT NULL DEFAULT TRUE;
ALTER TABLE profiles
    ADD COLUMN IF NOT EXISTS avatar_source TEXT NOT NULL DEFAULT 'NONE';
ALTER TABLE profiles
    ADD COLUMN IF NOT EXISTS avatar_content_hash TEXT;

DO $$
BEGIN
    IF NOT EXISTS (
        SELECT 1 FROM pg_constraint
        WHERE conrelid = 'profiles'::regclass
          AND conname = 'ck_profiles_avatar_source'
    ) THEN
        ALTER TABLE profiles ADD CONSTRAINT ck_profiles_avatar_source
            CHECK (avatar_source IN ('NONE', 'GOOGLE'));
    END IF;
END
$$;

UPDATE profiles
SET avatar_source = CASE WHEN avatar_object_key IS NULL THEN 'NONE' ELSE 'GOOGLE' END
WHERE avatar_source = 'NONE' AND avatar_object_key IS NOT NULL;

-- Raw provider URLs are never retained. A later authenticated session can retry from verified claims.
UPDATE outbox_events
SET payload = payload - 'sourceUrl' - 'source_url'
WHERE event_type = 'PROFILE_AVATAR_GOOGLE_IMPORT_REQUESTED'
  AND (payload ? 'sourceUrl' OR payload ? 'source_url');
