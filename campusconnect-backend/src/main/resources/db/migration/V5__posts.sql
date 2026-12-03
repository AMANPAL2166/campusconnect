CREATE TABLE posts (
                       id            BIGINT        NOT NULL AUTO_INCREMENT,
                       author_id     BIGINT        NOT NULL,
                       type          VARCHAR(15)   NOT NULL,
                       content       VARCHAR(2000) NOT NULL,
                       image_key     VARCHAR(255)  NULL,                -- filled by the storage branch
                       collab_status VARCHAR(10)   NULL,                -- NULL = not a collaboration post
                       deleted_at    DATETIME(6)   NULL,                -- soft delete (Phase E)
                       created_at    DATETIME(6)   NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
                       updated_at    DATETIME(6)   NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),
                       PRIMARY KEY (id),                                -- campus feed walks this backwards: id < :cursor
                       KEY idx_posts_author (author_id, id),            -- profile posts + (later) following feed
                       CONSTRAINT fk_posts_author FOREIGN KEY (author_id) REFERENCES users (id),
                       CONSTRAINT chk_posts_type CHECK (type IN ('QUESTION','IDEA','PROJECT','ACTIVITY','MEME','DISCUSSION')),
                       CONSTRAINT chk_posts_collab CHECK (collab_status IS NULL OR collab_status IN ('OPEN','CLOSED'))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE post_skills (
                             post_id  BIGINT NOT NULL,
                             skill_id BIGINT NOT NULL,
                             PRIMARY KEY (post_id, skill_id),                 -- "skills this post needs" + no duplicates
                             CONSTRAINT fk_ps_post  FOREIGN KEY (post_id)  REFERENCES posts (id),
                             CONSTRAINT fk_ps_skill FOREIGN KEY (skill_id) REFERENCES skills (id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;