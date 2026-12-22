-- "open collaboration posts, newest first": WHERE collab_status = 'OPEN' AND id < ? ORDER BY id DESC
ALTER TABLE posts ADD KEY idx_posts_collab (collab_status, id);

-- "which posts need skill X": WHERE skill_id IN (...) -> post_id  (covering, the PK cannot start from skill_id)
ALTER TABLE post_skills ADD KEY idx_post_skills_skill (skill_id, post_id);

-- Keyword search over post text. Kept ALONE on purpose: the first FULLTEXT index on a table adds a hidden
-- FTS_DOC_ID column and REBUILDS the table, blocking writes while it runs. Trivial now, a maintenance
-- window on a big table. Needs innodb_ft_min_token_size=2 (compose + test container already set it).
ALTER TABLE posts ADD FULLTEXT KEY ft_posts_content (content);