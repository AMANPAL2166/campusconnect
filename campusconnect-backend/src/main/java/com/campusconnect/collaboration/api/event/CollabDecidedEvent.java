package com.campusconnect.collaboration.api.event;

/** Accept or reject only. Cancel sends nothing (keeps the author's inbox quiet, Phase F). */
public record CollabDecidedEvent(long requestId, long postId, long requesterId, long postAuthorId, Decision decision) {
    public enum Decision { ACCEPTED, REJECTED }   // own enum: listeners must not import collaboration.domain
}