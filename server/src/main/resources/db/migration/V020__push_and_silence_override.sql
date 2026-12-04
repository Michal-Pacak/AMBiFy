-- 0.7.11: Google's push channel (FCM) and the parents' remote "silence / sound back".
-- One FCM address per signed-in phone (device session); dropped with the session.
CREATE TABLE push_tokens (
    session_id TEXT PRIMARY KEY,
    user_id TEXT NOT NULL,
    token TEXT NOT NULL,
    updated_at INTEGER NOT NULL
);
-- The latest parent's command per student's account: QUIET until until_at (NULL: until given back) or LOUD.
CREATE TABLE silence_overrides (
    user_id TEXT PRIMARY KEY,
    kind TEXT NOT NULL,
    at INTEGER NOT NULL,
    until_at INTEGER,
    by_name TEXT NOT NULL
);
-- Which command a phone has applied (the parent sees whether it arrived).
ALTER TABLE school_silence_phones ADD COLUMN applied_at INTEGER;
