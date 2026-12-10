CREATE TABLE collaboration_requests (
                                        id           BIGINT       NOT NULL AUTO_INCREMENT,
                                        post_id      BIGINT       NOT NULL,
                                        requester_id BIGINT       NOT NULL,
                                        message      VARCHAR(500) NULL,
                                        status       VARCHAR(10)  NOT NULL DEFAULT 'PENDING',
                                        decided_at   DATETIME(6)  NULL,
    -- 1 while the request is "live" (PENDING or ACCEPTED), NULL otherwise.
    -- NULLs never collide in a UNIQUE index, so the key below allows many CANCELLED/REJECTED rows per
    -- (post, user) but only ONE live row. MySQL has no partial unique index, this is the workaround (Phase E, E2).
    -- If a new "live" status is ever added, this expression MUST change too (a test covers every status).
                                        active_flag  TINYINT GENERATED ALWAYS AS (CASE WHEN status IN ('PENDING','ACCEPTED') THEN 1 ELSE NULL END) STORED,
                                        created_at   DATETIME(6)  NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
                                        updated_at   DATETIME(6)  NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),
                                        PRIMARY KEY (id),
                                        UNIQUE KEY uk_collab_active (post_id, requester_id, active_flag),
                                        KEY idx_collab_post_status (post_id, status, id),     -- author inbox: post + status, ordered by id
                                        KEY idx_collab_requester (requester_id, id),          -- "my requests", newest first
                                        CONSTRAINT fk_collab_post      FOREIGN KEY (post_id)      REFERENCES posts (id),
                                        CONSTRAINT fk_collab_requester FOREIGN KEY (requester_id) REFERENCES users (id),
                                        CONSTRAINT chk_collab_status CHECK (status IN ('PENDING','ACCEPTED','REJECTED','CANCELLED'))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;