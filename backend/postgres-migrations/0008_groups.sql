-- Redesign v2 Phase 4: groups, membership, and the group an expense or payment belongs to.
-- Forward-only and safe to re-run (IF NOT EXISTS, CREATE OR REPLACE and catalog checks).

-- 1. Groups. Rows are never deleted: a group with no members left is marked DELETED so its
-- immutable expenses keep their reference.
CREATE TABLE IF NOT EXISTS groups (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    name TEXT NOT NULL CHECK (length(btrim(name)) BETWEEN 1 AND 60 AND name = btrim(name)),
    kind TEXT NOT NULL CHECK (kind IN ('TRIP', 'FLAT', 'DINNER', 'GIFT', 'OTHER')),
    created_by_user_id UUID REFERENCES users(id) ON DELETE SET NULL,
    state TEXT NOT NULL DEFAULT 'ACTIVE' CHECK (state IN ('ACTIVE', 'DELETED')),
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    deleted_at TIMESTAMPTZ,
    CHECK ((state = 'ACTIVE') = (deleted_at IS NULL))
);

-- 2. Membership. Leaving sets left_at; adding someone back clears it (one row per person).
CREATE TABLE IF NOT EXISTS group_members (
    group_id UUID NOT NULL REFERENCES groups(id) ON DELETE CASCADE,
    user_id UUID NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    added_by_user_id UUID REFERENCES users(id) ON DELETE SET NULL,
    joined_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    left_at TIMESTAMPTZ,
    PRIMARY KEY (group_id, user_id),
    CHECK (left_at IS NULL OR left_at >= joined_at)
);

CREATE INDEX IF NOT EXISTS idx_group_members_active_user
    ON group_members(user_id, group_id)
    WHERE left_at IS NULL;

CREATE OR REPLACE FUNCTION setry_is_active_group_member(target_group UUID, target_user UUID)
RETURNS BOOLEAN
LANGUAGE sql
STABLE
AS $$
    SELECT EXISTS (
        SELECT 1
        FROM group_members m
        JOIN groups g ON g.id = m.group_id
        WHERE m.group_id = target_group
          AND m.user_id = target_user
          AND m.left_at IS NULL
          AND g.state = 'ACTIVE'
    )
$$;

-- A person joins (or rejoins) only when added by themselves as the creator of a new group, or by
-- an active member who is their active mutual friend and neither has blocked the other.
CREATE OR REPLACE FUNCTION setry_validate_group_member()
RETURNS TRIGGER
LANGUAGE plpgsql
AS $$
DECLARE
    group_state TEXT;
    group_creator UUID;
BEGIN
    IF TG_OP = 'UPDATE' THEN
        IF NEW.group_id IS DISTINCT FROM OLD.group_id OR NEW.user_id IS DISTINCT FROM OLD.user_id THEN
            RAISE EXCEPTION 'Group membership identity is immutable' USING ERRCODE = '23514';
        END IF;
        -- Leaving, or the adder's identity being removed with their account.
        IF OLD.left_at IS NULL OR NEW.left_at IS NOT NULL THEN
            IF NEW.joined_at IS DISTINCT FROM OLD.joined_at THEN
                RAISE EXCEPTION 'Group membership join time is immutable' USING ERRCODE = '23514';
            END IF;
            RETURN NEW;
        END IF;
        -- Rejoining after leaving: validated like a new member below.
    END IF;

    SELECT state, created_by_user_id INTO group_state, group_creator
    FROM groups WHERE id = NEW.group_id;
    IF group_state IS DISTINCT FROM 'ACTIVE' THEN
        RAISE EXCEPTION 'Group is not active' USING ERRCODE = '23514';
    END IF;

    IF NEW.added_by_user_id IS NULL THEN
        RAISE EXCEPTION 'Group member requires who added them' USING ERRCODE = '23514';
    END IF;

    IF NEW.added_by_user_id = NEW.user_id THEN
        IF NEW.user_id IS DISTINCT FROM group_creator OR TG_OP = 'UPDATE' OR EXISTS (
            SELECT 1 FROM group_members WHERE group_id = NEW.group_id
        ) THEN
            RAISE EXCEPTION 'Only the creator adds themselves, as the first member'
                USING ERRCODE = '23514';
        END IF;
        RETURN NEW;
    END IF;

    IF NOT setry_is_active_group_member(NEW.group_id, NEW.added_by_user_id) THEN
        RAISE EXCEPTION 'Only an active member can add people' USING ERRCODE = '23514';
    END IF;

    PERFORM setry_lock_social_pair(NEW.added_by_user_id, NEW.user_id);
    IF NOT EXISTS (
        SELECT 1
        FROM friendships f
        JOIN users adder ON adder.id = NEW.added_by_user_id
        JOIN users added ON added.id = NEW.user_id
        WHERE f.user_low_id = LEAST(NEW.added_by_user_id, NEW.user_id)
          AND f.user_high_id = GREATEST(NEW.added_by_user_id, NEW.user_id)
          AND adder.status = 'ACTIVE'
          AND added.status = 'ACTIVE'
    ) OR EXISTS (
        SELECT 1 FROM blocked_users
        WHERE (blocker_id = NEW.added_by_user_id AND blocked_id = NEW.user_id)
           OR (blocker_id = NEW.user_id AND blocked_id = NEW.added_by_user_id)
    ) THEN
        RAISE EXCEPTION 'A member adds only their active mutual friends' USING ERRCODE = '23514';
    END IF;

    RETURN NEW;
END
$$;

DROP TRIGGER IF EXISTS trg_validate_group_member ON group_members;
CREATE TRIGGER trg_validate_group_member
    BEFORE INSERT OR UPDATE ON group_members
    FOR EACH ROW EXECUTE FUNCTION setry_validate_group_member();

-- 3. The group an expense or payment belongs to; NULL outside groups. Set once at insert.
ALTER TABLE account_expenses ADD COLUMN IF NOT EXISTS group_id UUID REFERENCES groups(id);
ALTER TABLE payments ADD COLUMN IF NOT EXISTS group_id UUID REFERENCES groups(id);

CREATE INDEX IF NOT EXISTS idx_account_expenses_group
    ON account_expenses(group_id, created_at DESC, id DESC)
    WHERE group_id IS NOT NULL AND state = 'ACTIVE';
CREATE INDEX IF NOT EXISTS idx_payments_group
    ON payments(group_id, created_at DESC, id DESC)
    WHERE group_id IS NOT NULL;

CREATE OR REPLACE FUNCTION setry_validate_expense_group()
RETURNS TRIGGER
LANGUAGE plpgsql
AS $$
BEGIN
    IF NEW.group_id IS NOT NULL AND NOT setry_is_active_group_member(NEW.group_id, NEW.owner_user_id) THEN
        RAISE EXCEPTION 'Only an active member adds expenses to a group' USING ERRCODE = '23514';
    END IF;
    RETURN NEW;
END
$$;

DROP TRIGGER IF EXISTS trg_validate_expense_group ON account_expenses;
CREATE TRIGGER trg_validate_expense_group
    BEFORE INSERT ON account_expenses
    FOR EACH ROW EXECUTE FUNCTION setry_validate_expense_group();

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
       NEW.payload IS DISTINCT FROM OLD.payload OR
       NEW.group_id IS DISTINCT FROM OLD.group_id THEN
        RAISE EXCEPTION 'Finalized expense snapshots are immutable'
            USING ERRCODE = '23514';
    END IF;
    RETURN NEW;
END
$$;

CREATE OR REPLACE FUNCTION setry_validate_payment_group()
RETURNS TRIGGER
LANGUAGE plpgsql
AS $$
BEGIN
    IF NEW.group_id IS NOT NULL AND NOT (
        setry_is_active_group_member(NEW.group_id, NEW.from_user_id) AND
        setry_is_active_group_member(NEW.group_id, NEW.to_user_id)
    ) THEN
        RAISE EXCEPTION 'Both people must be active members of the group' USING ERRCODE = '23514';
    END IF;
    RETURN NEW;
END
$$;

DROP TRIGGER IF EXISTS trg_validate_payment_group ON payments;
CREATE TRIGGER trg_validate_payment_group
    BEFORE INSERT ON payments
    FOR EACH ROW EXECUTE FUNCTION setry_validate_payment_group();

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
       NEW.created_at IS DISTINCT FROM OLD.created_at OR
       NEW.group_id IS DISTINCT FROM OLD.group_id THEN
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

-- 4. Group members who are not friends: a GROUP_MEMBER participant links to another active
-- member of the expense's group. The two inline checks from 0003 are replaced by named ones.
DO $$
DECLARE
    constraint_name TEXT;
BEGIN
    FOR constraint_name IN
        SELECT conname FROM pg_constraint
        WHERE conrelid = 'expense_participants'::regclass
          AND contype = 'c'
          AND pg_get_constraintdef(oid) LIKE '%source%'
          AND conname NOT IN ('ck_expense_participants_source', 'ck_expense_participants_link')
    LOOP
        EXECUTE format('ALTER TABLE expense_participants DROP CONSTRAINT %I', constraint_name);
    END LOOP;
    IF NOT EXISTS (
        SELECT 1 FROM pg_constraint
        WHERE conrelid = 'expense_participants'::regclass AND conname = 'ck_expense_participants_source'
    ) THEN
        ALTER TABLE expense_participants ADD CONSTRAINT ck_expense_participants_source CHECK (
            source IN ('SELF', 'FRIEND', 'GROUP_MEMBER', 'REGISTERED_GUEST', 'SAVED_LOCAL_NAME', 'MANUAL_GUEST')
        );
    END IF;
    IF NOT EXISTS (
        SELECT 1 FROM pg_constraint
        WHERE conrelid = 'expense_participants'::regclass AND conname = 'ck_expense_participants_link'
    ) THEN
        -- FRIEND and GROUP_MEMBER may lose their link when that account is deleted.
        ALTER TABLE expense_participants ADD CONSTRAINT ck_expense_participants_link CHECK (
            (source = 'SELF' AND linked_user_id IS NOT NULL) OR
            source IN ('FRIEND', 'GROUP_MEMBER') OR
            (source IN ('REGISTERED_GUEST', 'SAVED_LOCAL_NAME', 'MANUAL_GUEST') AND linked_user_id IS NULL)
        );
    END IF;
END
$$;

CREATE OR REPLACE FUNCTION setry_validate_expense_participant()
RETURNS TRIGGER
LANGUAGE plpgsql
AS $$
DECLARE
    expense_owner_id UUID;
    expense_group_id UUID;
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

    SELECT owner_user_id, group_id INTO expense_owner_id, expense_group_id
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
    ELSIF NEW.source = 'GROUP_MEMBER' THEN
        IF NEW.linked_user_id IS NULL OR NEW.linked_user_id = expense_owner_id THEN
            RAISE EXCEPTION 'GROUP_MEMBER participant requires a distinct linked user'
                USING ERRCODE = '23514';
        END IF;
        IF expense_group_id IS NULL OR
           NOT setry_is_active_group_member(expense_group_id, NEW.linked_user_id) OR
           NOT EXISTS (SELECT 1 FROM users WHERE id = NEW.linked_user_id AND status = 'ACTIVE') OR
           EXISTS (
               SELECT 1 FROM blocked_users
               WHERE (blocker_id = expense_owner_id AND blocked_id = NEW.linked_user_id)
                  OR (blocker_id = NEW.linked_user_id AND blocked_id = expense_owner_id)
           ) THEN
            RAISE EXCEPTION 'Linked participant is not an active member of the expense group'
                USING ERRCODE = '23514';
        END IF;
    END IF;

    RETURN NEW;
END
$$;

-- 5. Activity: "added you to a group".
DO $$
BEGIN
    IF EXISTS (
        SELECT 1 FROM pg_constraint
        WHERE conrelid = 'activity_events'::regclass AND conname = 'ck_activity_events_event_type'
          AND pg_get_constraintdef(oid) NOT LIKE '%GROUP_MEMBER_ADDED%'
    ) THEN
        ALTER TABLE activity_events DROP CONSTRAINT ck_activity_events_event_type;
    END IF;
    IF NOT EXISTS (
        SELECT 1 FROM pg_constraint
        WHERE conrelid = 'activity_events'::regclass AND conname = 'ck_activity_events_event_type'
    ) THEN
        ALTER TABLE activity_events ADD CONSTRAINT ck_activity_events_event_type CHECK (
            event_type IN (
                'EXPENSE_CREATED', 'FRIEND_REQUEST_RECEIVED', 'FRIENDSHIP_CREATED',
                'PAYMENT_RECORDED', 'PAYMENT_CONFIRMED', 'PAYMENT_UNDONE',
                'PAYMENT_NOT_RECEIVED', 'REMINDER_RECEIVED', 'GROUP_MEMBER_ADDED'
            )
        );
    END IF;
END
$$;

-- The runtime role is provisioned per environment; grant only when it exists.
DO $$
BEGIN
    IF EXISTS (SELECT 1 FROM pg_roles WHERE rolname = 'setry_dev_worker') THEN
        GRANT SELECT, INSERT, UPDATE ON groups, group_members TO setry_dev_worker;
        GRANT EXECUTE ON FUNCTION setry_is_active_group_member(UUID, UUID) TO setry_dev_worker;
    END IF;
END
$$;
