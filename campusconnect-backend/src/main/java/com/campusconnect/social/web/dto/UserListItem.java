package com.campusconnect.social.web.dto;

import com.fasterxml.jackson.annotation.JsonProperty;

public record UserListItem(long id, String displayName, String avatarUrl, String department,
                           @JsonProperty("isFollowing") boolean following) {}