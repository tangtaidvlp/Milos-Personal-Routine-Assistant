-- F021: Buddy shared context. Noticed items (patterns Buddy found in the user's history) and the
-- date of each user's last pattern check.
-- Apply to prod BEFORE deploying F021 (prod uses ddl-auto: validate), after db/F020-activity-history.sql.
-- Idempotent: safe to run more than once. No backfill.
--   psql "$DATABASE_URL" -f db/F021-buddy-shared-context.sql

ALTER TABLE users ADD COLUMN IF NOT EXISTS noticed_checked_on DATE;

CREATE TABLE IF NOT EXISTS noticed_item (
    id           UUID         PRIMARY KEY,
    user_id      UUID         NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    kind         VARCHAR(24)  NOT NULL,
    subject_key  VARCHAR(64)  NOT NULL,
    subject_name VARCHAR(255),
    text         VARCHAR(300) NOT NULL,
    status       VARCHAR(8)   NOT NULL,
    noticed_on   DATE         NOT NULL,
    cleared_on   DATE
);

CREATE UNIQUE INDEX IF NOT EXISTS ux_noticed_item_user_kind_subject ON noticed_item (user_id, kind, subject_key);
