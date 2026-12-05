-- 0.8.0: Kalendarz. Phones keep their own copy and ask for what changed since the last "rev" they saw, like Lists:
-- every change in a community takes the next number of its counter (calendar_revs) and stores it on the changed row.
-- Deleted events and categories stay as rows with deleted = 1, so phones learn about the deletion.

CREATE TABLE calendar_revs (
    organization_id TEXT PRIMARY KEY REFERENCES organizations(id) ON DELETE CASCADE,
    rev             INTEGER NOT NULL
);

-- event_values: JSON (shared EventValues: dates, people, recurrence rule, reminders…); exceptions: JSON list of
-- OccurrenceException ("Tylko to"). A repeated event is one row with its rule, never one row per occurrence.
-- pending: added "po zatwierdzeniu" (request_id in permission_requests). source_organization_id: C1, after 0.8.0.
CREATE TABLE calendar_events (
    id                     TEXT PRIMARY KEY,
    organization_id        TEXT NOT NULL REFERENCES organizations(id) ON DELETE CASCADE,
    kind                   TEXT NOT NULL,
    event_values           TEXT NOT NULL,
    exceptions             TEXT NOT NULL DEFAULT '[]',
    created_by             TEXT NOT NULL,
    created_at             INTEGER NOT NULL,
    changed_by             TEXT,
    changed_at             INTEGER,
    pending                INTEGER NOT NULL DEFAULT 0,
    request_id             TEXT,
    source_organization_id TEXT,
    deleted                INTEGER NOT NULL DEFAULT 0,
    rev                    INTEGER NOT NULL
);
CREATE INDEX calendar_events_rev ON calendar_events (organization_id, rev);

-- The circle's categories (6 starting ones made at the first sync, at most 12).
CREATE TABLE calendar_categories (
    id              TEXT PRIMARY KEY,
    organization_id TEXT NOT NULL REFERENCES organizations(id) ON DELETE CASCADE,
    name            TEXT NOT NULL,
    color           INTEGER NOT NULL,
    position        INTEGER NOT NULL,
    deleted         INTEGER NOT NULL DEFAULT 0,
    rev             INTEGER NOT NULL
);
CREATE INDEX calendar_categories_rev ON calendar_categories (organization_id, rev);

-- A member's colour, the same for the whole circle (none yet = picked from the order of joining, on the phone).
CREATE TABLE calendar_person_colors (
    organization_id TEXT NOT NULL REFERENCES organizations(id) ON DELETE CASCADE,
    user_id         TEXT NOT NULL,
    color           INTEGER NOT NULL,
    rev             INTEGER NOT NULL,
    PRIMARY KEY (organization_id, user_id)
);

-- The circle's settings: its voivodeship for the winter holidays of the MEN calendar; C1: whether it takes events
-- from other circles (OFF / APPROVAL / ON, off by default).
CREATE TABLE calendar_settings (
    organization_id TEXT PRIMARY KEY REFERENCES organizations(id) ON DELETE CASCADE,
    region          TEXT,
    accept_others   TEXT NOT NULL DEFAULT 'OFF',
    rev             INTEGER NOT NULL
);

-- C1 (after 0.8.0, only the data model now): an event of one circle shown in another, a link, not a copy.
CREATE TABLE calendar_event_links (
    event_id               TEXT NOT NULL REFERENCES calendar_events(id) ON DELETE CASCADE,
    target_organization_id TEXT NOT NULL REFERENCES organizations(id) ON DELETE CASCADE,
    status                 TEXT NOT NULL,
    hidden                 INTEGER NOT NULL DEFAULT 0,
    created_by             TEXT NOT NULL,
    created_at             INTEGER NOT NULL,
    PRIMARY KEY (event_id, target_organization_id)
);

-- Changes already done, by the phone's change id: a change sent again (the answer got lost) is not done twice.
CREATE TABLE calendar_changes_done (
    id         TEXT PRIMARY KEY,
    user_id    TEXT NOT NULL,
    ok         INTEGER NOT NULL,
    message    TEXT,
    queued     INTEGER NOT NULL DEFAULT 0,
    created_at INTEGER NOT NULL
);
