package com.campusconnect.social.api.event;

/** Published only when a like row was really inserted, and never for liking your own post. */
public record PostLikedEvent(long likerId, long postId, long postAuthorId) {}