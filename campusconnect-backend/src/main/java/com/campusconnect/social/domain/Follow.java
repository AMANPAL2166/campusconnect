package com.campusconnect.social.domain;

import jakarta.persistence.EmbeddedId;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;

/** Read-side mapping only. Rows are written by a native INSERT (see FollowRepository). */
@Entity
@Table(name = "follows")
public class Follow {

    @EmbeddedId
    private FollowId id;

    protected Follow() {}

    public FollowId getId() { return id; }
}