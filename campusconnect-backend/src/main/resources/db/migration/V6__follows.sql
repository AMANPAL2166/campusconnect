CREATE TABLE follows (
                         follower_id BIGINT      NOT NULL,
                         followee_id BIGINT      NOT NULL,
                         created_at  DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
                         PRIMARY KEY (follower_id, followee_id),                -- duplicate follow impossible; "whom do I follow?" is a covering scan
                         KEY idx_follows_followee (followee_id, follower_id),   -- "who follows X?" + follower count
                         CONSTRAINT fk_follows_follower FOREIGN KEY (follower_id) REFERENCES users (id),
                         CONSTRAINT fk_follows_followee FOREIGN KEY (followee_id) REFERENCES users (id),
                         CONSTRAINT chk_follows_not_self CHECK (follower_id <> followee_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;