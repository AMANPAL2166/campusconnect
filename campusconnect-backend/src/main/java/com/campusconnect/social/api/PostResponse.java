package com.campusconnect.social.api;

import com.campusconnect.social.domain.CollabStatus;
import com.campusconnect.social.domain.PostType;
import com.fasterxml.jackson.annotation.JsonProperty;

import java.time.Instant;
import java.util.List;

/** Public contract of the social module: other modules (search) may return this type. */
public record PostResponse(long id, Author author, PostType type, String content, String imageUrl,
                           Collab collab, Stats stats, Viewer viewer, Instant createdAt) {

    public record Author(long id, String displayName, String avatarUrl, String department) {}
    public record Collab(CollabStatus status, List<String> requiredSkills) {}
    public record Stats(long likeCount, long commentCount) {}
    public record Viewer(@JsonProperty("isAuthor") boolean author, @JsonProperty("liked") boolean liked,
                         String collabRequestStatus) {}
}