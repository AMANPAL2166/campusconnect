package com.campusconnect.social.web.dto;

import com.campusconnect.social.domain.PostType;
import jakarta.validation.constraints.*;

import java.util.List;

/** No authorId, no id, no createdAt, no collab status: the server decides those (Phase F). */
public record CreatePostRequest(
        @NotNull PostType type,
        @NotBlank @Size(max = 2000) String content,
        Boolean collabOpen,
        @Size(max = 10) List<@NotNull @Size(max = 100) String> requiredSkills) {}