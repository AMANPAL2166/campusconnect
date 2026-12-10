package com.campusconnect.social.web.dto;

import com.campusconnect.social.domain.CollabStatus;
import com.campusconnect.social.domain.PostType;
import com.fasterxml.jackson.annotation.JsonProperty;

import java.time.Instant;
import java.util.List;

/** Same shape for feed, profile posts and single post (Phase F). collabRequestStatus arrives with the collab branch. */
public record PostResponse(long id, Author author, PostType type, String content, String imageUrl,
                           Collab collab, Stats stats, Viewer viewer, Instant createdAt) {

    public record Author(long id, String displayName, String avatarUrl, String department) {}

    /** null for non-collaboration posts. */
    public record Collab(CollabStatus status, List<String> requiredSkills) {}

    public record Stats(long likeCount, long commentCount) {}

    public record Viewer(@JsonProperty("isAuthor") boolean author, @JsonProperty("liked") boolean liked,
                         String collabRequestStatus) {}   // null | PENDING | ACCEPTED | REJECTED | CANCELLED
    }