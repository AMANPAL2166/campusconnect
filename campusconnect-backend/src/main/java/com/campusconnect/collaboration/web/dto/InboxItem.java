package com.campusconnect.collaboration.web.dto;

import com.campusconnect.collaboration.domain.RequestStatus;
import java.time.Instant;
import java.util.List;

public record InboxItem(long id, RequestStatus status, String message, Requester requester,
                        Instant createdAt, Instant decidedAt) {
    /** Enough for the author to decide without opening another page. No email. */
    public record Requester(long id, String displayName, String avatarUrl, String department, List<String> skills) {}
}