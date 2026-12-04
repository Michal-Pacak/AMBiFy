-- 0.7.12: silence schedules of a student's phones (night, homework…), set by the parents.
CREATE TABLE silence_schedules (
    id TEXT PRIMARY KEY,
    student_id TEXT NOT NULL,
    organization_id TEXT NOT NULL,
    name TEXT NOT NULL,
    from_min INTEGER NOT NULL,
    to_min INTEGER NOT NULL,
    days TEXT NOT NULL,
    enabled INTEGER NOT NULL DEFAULT 1,
    paused_until TEXT,
    by_name TEXT NOT NULL,
    created_at INTEGER NOT NULL
);
CREATE INDEX silence_schedules_student ON silence_schedules(student_id);
-- Why a phone is quiet now (school, a schedule's name, a parent) and until when.
ALTER TABLE school_silence_phones ADD COLUMN why TEXT;
ALTER TABLE school_silence_phones ADD COLUMN quiet_until INTEGER;
