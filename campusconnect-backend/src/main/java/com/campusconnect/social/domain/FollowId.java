package com.campusconnect.social.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;

import java.io.Serializable;
import java.util.Objects;

@Embeddable
public class FollowId implements Serializable {

    @Column(name = "follower_id")
    private Long followerId;

    @Column(name = "followee_id")
    private Long followeeId;

    protected FollowId() {}

    public Long getFollowerId() { return followerId; }
    public Long getFolloweeId() { return followeeId; }

    @Override public boolean equals(Object o) {
        return o instanceof FollowId x && Objects.equals(followerId, x.followerId) && Objects.equals(followeeId, x.followeeId);
    }
    @Override public int hashCode() { return Objects.hash(followerId, followeeId); }
}