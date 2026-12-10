-- 0.8.2 (B-023, board 13b): the word belongs to a membership (person + community), not to the account.
-- Every community of a person gets the word the account had (before 0.8.2: "krag"); null = "grupa".
ALTER TABLE memberships ADD COLUMN group_word TEXT;
UPDATE memberships SET group_word = (SELECT users.group_word FROM users WHERE users.id = memberships.user_id);
-- Screen 1 after signing in is gone: nobody is asked as a new account any more.
UPDATE users SET group_word_ask = NULL WHERE group_word_ask = 'NEW';
