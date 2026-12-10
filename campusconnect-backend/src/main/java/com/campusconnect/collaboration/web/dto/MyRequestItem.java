package com.campusconnect.collaboration.web.dto;

import com.campusconnect.collaboration.domain.RequestStatus;
import java.time.Instant;

public record MyRequestItem(long id, RequestStatus status, String message, PostRef post,
                            Instant createdAt, Instant decidedAt) {
    /** post is null when the post was deleted since. */
    public record PostRef(long id, long authorId, String authorName, String contentPreview, String collabStatus) {}
}