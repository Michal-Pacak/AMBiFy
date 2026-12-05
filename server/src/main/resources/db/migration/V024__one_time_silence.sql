-- B-033 (plansza 15b, 05.12): a one-time silence schedule — only on this ISO date; NULL = weekly on days.
ALTER TABLE silence_schedules ADD COLUMN on_date TEXT;
