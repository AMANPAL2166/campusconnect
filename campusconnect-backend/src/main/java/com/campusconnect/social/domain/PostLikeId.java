package com.campusconnect.social.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;

import java.io.Serializable;
import java.util.Objects;

@Embeddable
public class PostLikeId implements Serializable {

    @Column(name = "post_id")
    private Long postId;

    @Column(name = "user_id")
    private Long userId;

    protected PostLikeId() {}

    public Long getPostId() { return postId; }
    public Long getUserId() { return userId; }

    @Override public boolean equals(Object o) {
        return o instanceof PostLikeId x && Objects.equals(postId, x.postId) && Objects.equals(userId, x.userId);
    }
    @Override public int hashCode() { return Objects.hash(postId, userId); }
}