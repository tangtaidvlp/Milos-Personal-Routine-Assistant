-- B018: Email unique in the DB, user_id foreign keys, required links NOT NULL.
-- Apply to prod BEFORE deploying B018 (prod uses ddl-auto: validate). The local DB needs it too:
-- ddl-auto: update does NOT change nullability on existing tables.
-- Idempotent: safe to run more than once. Fails if duplicate emails, orphan user_ids or NULLs
-- already exist (dev phase: none).
--   psql "$DATABASE_URL" -f db/B018-schema-integrity.sql

DO $$
DECLARE
    t text;
BEGIN
    IF NOT EXISTS (SELECT 1 FROM pg_constraint WHERE conname = 'ux_users_email') THEN
        ALTER TABLE users ADD CONSTRAINT ux_users_email UNIQUE (email);
    END IF;

    FOREACH t IN ARRAY ARRAY['refresh_tokens', 'user_setting', 'personal_goal',
                             'noticed_item', 'buddy_check_in', 'activity_record']
    LOOP
        IF NOT EXISTS (SELECT 1 FROM pg_constraint WHERE conname = 'fk_' || t || '_user') THEN
            EXECUTE format('ALTER TABLE %I ADD CONSTRAINT %I FOREIGN KEY (user_id) REFERENCES users (id)',
                           t, 'fk_' || t || '_user');
        END IF;
    END LOOP;
END $$;

ALTER TABLE users ALTER COLUMN email SET NOT NULL;
ALTER TABLE daily_routine ALTER COLUMN user_id SET NOT NULL;
ALTER TABLE daily_routine ALTER COLUMN date SET NOT NULL;
ALTER TABLE default_routine ALTER COLUMN user_id SET NOT NULL;
ALTER TABLE default_routine ALTER COLUMN routine_type SET NOT NULL;
ALTER TABLE daily_task ALTER COLUMN daily_routine_id SET NOT NULL;
ALTER TABLE routine_task_template ALTER COLUMN default_routine_id SET NOT NULL;
