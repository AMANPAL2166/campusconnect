CREATE TABLE notifications (
                               id           BIGINT      NOT NULL AUTO_INCREMENT,
                               recipient_id BIGINT      NOT NULL,
                               actor_id     BIGINT      NULL,                 -- who caused it (NULL = system notice)
                               type         VARCHAR(25) NOT NULL,
                               entity_type  VARCHAR(15) NULL,                 -- polymorphic target: no real FK possible (Phase E)
                               entity_id    BIGINT      NULL,
                               read_at      DATETIME(6) NULL,
                               created_at   DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
                               PRIMARY KEY (id),
                               KEY idx_notif_recipient (recipient_id, id),    -- list: WHERE recipient_id = ? AND id < ? ORDER BY id DESC
                               KEY idx_notif_unread    (recipient_id, read_at), -- unread poll + read-all: covering index
                               KEY idx_notif_created   (created_at),          -- retention purge: WHERE created_at < ?
                               CONSTRAINT fk_notif_recipient FOREIGN KEY (recipient_id) REFERENCES users (id),
                               CONSTRAINT fk_notif_actor     FOREIGN KEY (actor_id)     REFERENCES users (id),
                               CONSTRAINT chk_notif_type CHECK (type IN ('NEW_FOLLOWER','COLLAB_REQUESTED','COLLAB_ACCEPTED',
                                                                         'COLLAB_REJECTED','POST_LIKED','COMMENT_ADDED','MESSAGE_RECEIVED')),
                               CONSTRAINT chk_notif_entity CHECK (entity_type IS NULL OR entity_type IN ('POST','COMMENT','REQUEST','USER'))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;