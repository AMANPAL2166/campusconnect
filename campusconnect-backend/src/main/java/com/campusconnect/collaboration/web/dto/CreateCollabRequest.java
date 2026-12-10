package com.campusconnect.collaboration.web.dto;

import jakarta.validation.constraints.Size;

public record CreateCollabRequest(@Size(max = 500) String message) {}