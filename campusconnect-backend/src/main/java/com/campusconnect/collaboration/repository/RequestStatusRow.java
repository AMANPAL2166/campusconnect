package com.campusconnect.collaboration.repository;

import com.campusconnect.collaboration.domain.RequestStatus;

public record RequestStatusRow(Long postId, RequestStatus status) {}