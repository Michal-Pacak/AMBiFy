-- 0.7.10: school silence. A parent switches it on for a student; the phones of the student's account go fully quiet
-- from the first to the last lesson. Each phone (device session) reports whether Android lets AMBiFy silence it
-- and when the student switched the silence off.
ALTER TABLE students ADD COLUMN silent INTEGER NOT NULL DEFAULT 0;
ALTER TABLE students ADD COLUMN silenced_by TEXT;
CREATE TABLE school_silence_phones (
    session_id TEXT PRIMARY KEY,
    user_id TEXT NOT NULL,
    allowed INTEGER NOT NULL,
    quiet INTEGER NOT NULL DEFAULT 0,
    seen_at INTEGER NOT NULL
);
CREATE TABLE school_silence_offs (
    session_id TEXT NOT NULL,
    user_id TEXT NOT NULL,
    off_at INTEGER NOT NULL,
    on_at INTEGER,
    until_at INTEGER,
    PRIMARY KEY (session_id, off_at)
);
