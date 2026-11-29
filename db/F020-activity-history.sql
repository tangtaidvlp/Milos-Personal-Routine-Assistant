-- F020: Activity history. The user's time zone, a link from each daily task to the routine item it was
-- copied from, and one record per day-plan change.
-- Apply to prod BEFORE deploying F020 (prod uses ddl-auto: validate).
-- Idempotent: safe to run more than once. No backfill: existing rows keep nulls.
--   psql "$DATABASE_URL" -f db/F020-activity-history.sql
--
-- activity_record keeps ids only (no JPA relations); task_id has no FK so a record outlives its task
-- (specs/F020-activity-history, data-model §4).

ALTER TABLE users      ADD COLUMN IF NOT EXISTS time_zone  VARCHAR(64);
ALTER TABLE users      ADD COLUMN IF NOT EXISTS created_at TIMESTAMP WITH TIME ZONE;
ALTER TABLE daily_task ADD COLUMN IF NOT EXISTS routine_item_id UUID;

CREATE TABLE IF NOT EXISTS activity_record (
    id          UUID                     PRIMARY KEY,
    user_id     UUID                     NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    plan_date   DATE                     NOT NULL,
    kind        VARCHAR(16)              NOT NULL,
    actor       VARCHAR(8)               NOT NULL,
    task_id     UUID,
    task_name   VARCHAR(255),
    detail      VARCHAR(255),
    occurred_at TIMESTAMP WITH TIME ZONE NOT NULL
);

CREATE INDEX IF NOT EXISTS ix_activity_record_user_time ON activity_record (user_id, occurred_at);
CREATE INDEX IF NOT EXISTS ix_activity_record_time      ON activity_record (occurred_at);
-- Not unique: one plan per (user, date) is assumed, enforcing it is a separate fix.
CREATE INDEX IF NOT EXISTS ix_daily_routine_user_date   ON daily_routine (user_id, date);
CREATE INDEX IF NOT EXISTS ix_daily_task_routine        ON daily_task (daily_routine_id);
