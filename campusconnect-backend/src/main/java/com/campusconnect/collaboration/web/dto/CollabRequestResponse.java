package com.campusconnect.collaboration.web.dto;

import com.campusconnect.collaboration.domain.RequestStatus;

import java.time.Instant;

public record CollabRequestResponse(
        Long id,
        Long postId,
        RequestStatus status,
        String message,
        Instant createdAt,
        Instant decidedAt
) {
}