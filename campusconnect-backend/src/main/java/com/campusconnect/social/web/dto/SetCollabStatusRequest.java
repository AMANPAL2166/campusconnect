package com.campusconnect.social.web.dto;

import com.campusconnect.social.domain.CollabStatus;
import jakarta.validation.constraints.NotNull;

public record SetCollabStatusRequest(@NotNull CollabStatus status) {}