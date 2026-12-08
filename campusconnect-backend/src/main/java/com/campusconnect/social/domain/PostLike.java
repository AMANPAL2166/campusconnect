package com.campusconnect.social.domain;

import jakarta.persistence.EmbeddedId;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;

/** Read-side mapping only. Rows are written by a native INSERT (see PostLikeRepository). */
@Entity
@Table(name = "post_likes")
public class PostLike {

    @EmbeddedId
    private PostLikeId id;

    protected PostLike() {}

    public PostLikeId getId() { return id; }
}