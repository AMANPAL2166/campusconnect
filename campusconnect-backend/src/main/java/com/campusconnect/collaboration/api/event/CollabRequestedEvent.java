package com.campusconnect.collaboration.api.event;

public record CollabRequestedEvent(long requestId, long postId, long requesterId, long postAuthorId) {}