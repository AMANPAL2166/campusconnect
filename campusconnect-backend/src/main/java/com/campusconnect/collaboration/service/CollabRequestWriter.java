package com.campusconnect.collaboration.service;

import com.campusconnect.collaboration.api.event.CollabRequestedEvent;
import com.campusconnect.collaboration.domain.CollabRequest;
import com.campusconnect.collaboration.repository.CollaborationRequestRepository;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Separate bean => a REAL transaction that ENDS before CollaborationService catches a duplicate-key error
 * (a violation poisons the surrounding tx: Phase D/E). The event is published INSIDE the tx so an
 * AFTER_COMMIT listener will fire; if the flush throws, no event is published.
 */
@Component
class CollabRequestWriter {

    private final CollaborationRequestRepository requests;
    private final ApplicationEventPublisher events;

    CollabRequestWriter(CollaborationRequestRepository requests, ApplicationEventPublisher events) {
        this.requests = requests; this.events = events;
    }

    @Transactional
    CollabRequest create(long postId, long requesterId, String message, long postAuthorId) {
        CollabRequest r = requests.saveAndFlush(new CollabRequest(postId, requesterId, message));   // INSERT now
        events.publishEvent(new CollabRequestedEvent(r.getId(), postId, requesterId, postAuthorId));
        return r;
    }
}