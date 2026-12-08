CREATE TABLE post_likes (
                            post_id    BIGINT      NOT NULL,
                            user_id    BIGINT      NOT NULL,
                            created_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
                            PRIMARY KEY (post_id, user_id),       -- 1 like per user per post (atomic) + like count + "did I like these?"
    -- NOTE: the FK on user_id makes MySQL create an implicit index on user_id too (Phase E).
                            CONSTRAINT fk_pl_post FOREIGN KEY (post_id) REFERENCES posts (id),
                            CONSTRAINT fk_pl_user FOREIGN KEY (user_id) REFERENCES users (id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE comments (
                          id         BIGINT        NOT NULL AUTO_INCREMENT,
                          post_id    BIGINT        NOT NULL,
                          author_id  BIGINT        NOT NULL,
                          content    VARCHAR(1000) NOT NULL,
                          deleted_at DATETIME(6)   NULL,        -- soft delete (Phase E)
                          created_at DATETIME(6)   NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
                          updated_at DATETIME(6)   NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),
                          PRIMARY KEY (id),
                          KEY idx_comments_post (post_id, id),  -- "comments on this post, oldest first, after cursor" + batched counts
                          CONSTRAINT fk_comments_post   FOREIGN KEY (post_id)   REFERENCES posts (id),
                          CONSTRAINT fk_comments_author FOREIGN KEY (author_id) REFERENCES users (id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;