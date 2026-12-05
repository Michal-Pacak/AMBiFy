-- Plansza 16b (05.12): approving only some fields of a change; the requester gets a note in "Czeka na Ciebie".
ALTER TABLE permission_requests ADD COLUMN decision_note TEXT;
ALTER TABLE permission_requests ADD COLUMN note_seen INTEGER NOT NULL DEFAULT 1;
