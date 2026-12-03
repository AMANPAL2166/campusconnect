package com.campusconnect.social.web.dto;

import com.campusconnect.social.domain.CollabStatus;
import com.campusconnect.social.domain.PostType;
import com.fasterxml.jackson.annotation.JsonProperty;

import java.time.Instant;
import java.util.List;

/** Same shape for feed, profile posts and single post (Phase F). stats/liked/collabRequestStatus arrive in later branches. */
public record PostResponse(long id, Author author, PostType type, String content, String imageUrl,
                           Collab collab, Viewer viewer, Instant createdAt) {

    public record Author(long id, String displayName, String avatarUrl, String department) {}

    /** null for non-collaboration posts. */
    public record Collab(CollabStatus status, List<String> requiredSkills) {}

    public record Viewer(@JsonProperty("isAuthor") boolean author) {}
}