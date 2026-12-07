package com.campusconnect.social.web.dto;

import com.fasterxml.jackson.annotation.JsonProperty;

public record SocialStatsResponse(long followers, long following, long posts, Viewer viewer) {
    public record Viewer(@JsonProperty("isFollowing") boolean following) {}
}