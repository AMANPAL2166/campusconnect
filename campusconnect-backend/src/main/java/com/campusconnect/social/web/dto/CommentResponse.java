package com.campusconnect.social.web.dto;

import java.time.Instant;

public record CommentResponse(long id, long postId, Author author, String content, Viewer viewer, Instant createdAt) {

    public record Author(long id, String displayName, String avatarUrl) {}

    /** Lets React show the delete button without guessing the permission rules. The server still re-checks on DELETE. */
    public record Viewer(boolean canDelete) {}
}