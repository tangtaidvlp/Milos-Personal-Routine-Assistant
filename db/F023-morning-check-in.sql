-- F023: Morning check-in. One row per user per local day the user visited: the claim, the check-in
-- state and the visit record.
-- Apply to prod BEFORE deploying F023 (prod uses ddl-auto: validate), after db/F022-unified-buddy-chat.sql.
-- Idempotent: safe to run more than once. No backfill.
--   psql "$DATABASE_URL" -f db/F023-morning-check-in.sql

CREATE TABLE IF NOT EXISTS buddy_check_in (
    id         UUID        PRIMARY KEY,
    user_id    UUID        NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    check_date DATE        NOT NULL,
    status     VARCHAR(8)  NOT NULL,
    attempts   INTEGER     NOT NULL,
    claimed_at TIMESTAMPTZ NOT NULL,
    CONSTRAINT ux_buddy_check_in_user_day UNIQUE (user_id, check_date)
);
