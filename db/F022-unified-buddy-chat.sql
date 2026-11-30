-- F022 Unified Buddy chat: one conversation per user.
-- Run ONCE, before the new backend starts, on every existing database (local and prod).
-- It EMPTIES the chat (both DELETEs), so never run it twice after release.
-- Test databases are built by Hibernate (ddl-auto) and don't need it.

DELETE FROM chat_message;
DELETE FROM chat_conversation;
DROP INDEX IF EXISTS ux_chat_conv_default;
DROP INDEX IF EXISTS ux_chat_conv_daily;
DROP INDEX IF EXISTS ux_chat_conv_reflection;
DROP INDEX IF EXISTS ux_chat_conv_personal_target;
ALTER TABLE chat_conversation DROP COLUMN IF EXISTS type;
ALTER TABLE chat_conversation DROP COLUMN IF EXISTS default_routine_id;
ALTER TABLE chat_conversation DROP COLUMN IF EXISTS routine_date;
CREATE UNIQUE INDEX IF NOT EXISTS ux_chat_conversation_user ON chat_conversation (user_id);
ALTER TABLE chat_message ADD COLUMN IF NOT EXISTS page VARCHAR(64);
