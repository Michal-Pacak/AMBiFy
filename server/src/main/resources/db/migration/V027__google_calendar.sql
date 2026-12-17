-- 0.8.3: Kalendarz Google grupy (plansza 17). One Google calendar per group, the same as the group's calendar both ways.

-- A sign-in in progress: made by [Dalej] (screen 2), filled by Google's return (/google/callback), used to list the
-- account's calendars and to connect one (screen 3). Gone after connecting or after an hour.
CREATE TABLE google_auths (
    id              TEXT PRIMARY KEY,
    organization_id TEXT NOT NULL REFERENCES organizations(id) ON DELETE CASCADE,
    user_id         TEXT NOT NULL,
    state           TEXT NOT NULL UNIQUE,
    email           TEXT,
    token           TEXT,
    result          TEXT,
    created_at      INTEGER NOT NULL
);

-- The group's connection. token: Google's refresh token, sealed with the server key (like the diary passwords).
-- pushed_rev: AMBiFy changes up to this calendar rev are in Google; sync_token: Google's mark for "changes since".
-- problem: EXPIRED / CALENDAR_GONE (GoogleProblem) until someone connects again.
CREATE TABLE google_connections (
    organization_id TEXT PRIMARY KEY REFERENCES organizations(id) ON DELETE CASCADE,
    email           TEXT NOT NULL,
    token           TEXT NOT NULL,
    calendar_id     TEXT NOT NULL,
    calendar_name   TEXT NOT NULL,
    connected_by    TEXT NOT NULL,
    connected_at    INTEGER NOT NULL,
    sync_token      TEXT,
    pushed_rev      INTEGER NOT NULL DEFAULT 0,
    last_sync_at    INTEGER,
    problem         TEXT
);
CREATE UNIQUE INDEX google_connections_calendar ON google_connections (calendar_id);

-- An AMBiFy event (or an extra activity from the Timetable, one way) and its Google event. synced_rev: the event's
-- rev when both were the same (a change coming back from Google is not sent to Google again); etag: Google's version
-- then. activity_hash: what the extra activity looked like when it was sent.
CREATE TABLE google_event_links (
    organization_id TEXT NOT NULL REFERENCES organizations(id) ON DELETE CASCADE,
    event_id        TEXT NOT NULL,
    google_id       TEXT NOT NULL,
    activity        INTEGER NOT NULL DEFAULT 0,
    synced_rev      INTEGER NOT NULL DEFAULT 0,
    etag            TEXT,
    activity_hash   TEXT,
    PRIMARY KEY (organization_id, event_id)
);
CREATE UNIQUE INDEX google_event_links_google ON google_event_links (organization_id, google_id);

-- What the synchronization did that someone may want to know later: conflicts (the losing version as JSON),
-- events Google would not take, problems with the connection. Server only (decision 16.12), for diagnosis.
CREATE TABLE google_sync_log (
    id              INTEGER PRIMARY KEY AUTOINCREMENT,
    organization_id TEXT NOT NULL REFERENCES organizations(id) ON DELETE CASCADE,
    at              INTEGER NOT NULL,
    direction       TEXT NOT NULL,
    event_id        TEXT,
    what            TEXT NOT NULL,
    lost            TEXT
);
CREATE INDEX google_sync_log_at ON google_sync_log (organization_id, at);
