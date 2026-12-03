-- 0.7.10 (D1 + B-021): the team marks a report as a bug or an idea; "Wyjaśnione" becomes "Odrzucone"
-- (the comment is optional now); the server gives register numbers from one counter.
ALTER TABLE bug_reports ADD COLUMN kind TEXT;
UPDATE bug_reports SET status = 'REJECTED' WHERE status = 'EXPLAINED';
UPDATE bug_report_history SET status = 'REJECTED' WHERE status = 'EXPLAINED';
-- The next free B-NNN: after the numbers already given here, and never below B-027 (the register in the repo ends
-- at B-026 on 2026-12-03). On the real server it is checked against the register when 0.7.10 is deployed.
INSERT INTO server_info(key, value)
SELECT 'next_bug_number', max(27, coalesce(max(CAST(substr(number, 3) AS INTEGER)) + 1, 27))
FROM bug_reports WHERE number LIKE 'B-%';
