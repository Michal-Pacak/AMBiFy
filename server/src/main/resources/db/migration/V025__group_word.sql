-- 0.8.2 (B-023, canvas Standardy, board 13): the word a person uses for a community, kept on their account.
-- group_word: a preset's key or an own word as JSON (GroupWords.encode); NULL = "Społeczność".
-- group_word_ask: NEW = screen 1 once after signing in, LEGACY = dialogue 1b on every start, NULL = never ask.
-- Accounts from before 0.8.2 keep "Krąg" and get the 1b question (D2).
ALTER TABLE users ADD COLUMN group_word TEXT;
ALTER TABLE users ADD COLUMN group_word_ask TEXT DEFAULT 'NEW';
UPDATE users SET group_word = 'krag', group_word_ask = 'LEGACY';
