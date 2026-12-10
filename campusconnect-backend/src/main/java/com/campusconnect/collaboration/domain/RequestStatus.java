package com.campusconnect.collaboration.domain;

public enum RequestStatus {
    PENDING, ACCEPTED, REJECTED, CANCELLED;

    /** Terminal states stay terminal. Only PENDING can move, and never back to PENDING. */
    public boolean canTransitionTo(RequestStatus next) {
        return this == PENDING && next != PENDING;
    }
}