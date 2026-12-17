-- Redesign v2 Phase 5: the character a person picks for themself. NULL means not picked yet, and
-- the app derives one from the account. Forward-only and safe to re-run.

ALTER TABLE profiles ADD COLUMN IF NOT EXISTS character_key TEXT;

DO $$
BEGIN
    IF NOT EXISTS (
        SELECT 1 FROM pg_constraint
        WHERE conname = 'profiles_character_key_check'
          AND conrelid = 'profiles'::regclass
    ) THEN
        ALTER TABLE profiles ADD CONSTRAINT profiles_character_key_check CHECK (
            character_key IS NULL OR character_key IN
                ('BOO', 'PUFF', 'ROSIE', 'NOVA', 'TRI', 'LOVEY', 'CLOVER', 'GUM')
        );
    END IF;
END $$;
