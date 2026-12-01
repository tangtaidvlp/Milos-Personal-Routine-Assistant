-- B017: One daily routine per (user, date) and one default routine per (user, routine type),
-- enforced by the database. Replaces the plain index ix_daily_routine_user_date.
-- Apply to prod BEFORE deploying B017 (prod uses ddl-auto: validate).
-- Idempotent: safe to run more than once. Fails if duplicate rows already exist (dev phase: none).
--   psql "$DATABASE_URL" -f db/B017-unique-day-plans.sql

DO $$
BEGIN
    IF NOT EXISTS (SELECT 1 FROM pg_constraint WHERE conname = 'ux_daily_routine_user_date') THEN
        ALTER TABLE daily_routine
            ADD CONSTRAINT ux_daily_routine_user_date UNIQUE (user_id, date);
    END IF;
    IF NOT EXISTS (SELECT 1 FROM pg_constraint WHERE conname = 'ux_default_routine_user_type') THEN
        ALTER TABLE default_routine
            ADD CONSTRAINT ux_default_routine_user_type UNIQUE (user_id, routine_type);
    END IF;
END $$;

DROP INDEX IF EXISTS ix_daily_routine_user_date;
