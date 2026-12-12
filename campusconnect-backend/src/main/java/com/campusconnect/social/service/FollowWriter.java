package com.campusconnect.social.service;

import com.campusconnect.social.api.event.UserFollowedEvent;
import com.campusconnect.social.repository.FollowRepository;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/** Real transaction that ENDS before FollowService catches a duplicate-key error (Phase D/E). */
@Component
class FollowWriter {

    private final FollowRepository follows;
    private final ApplicationEventPublisher events;

    FollowWriter(FollowRepository follows, ApplicationEventPublisher events) {
        this.follows = follows; this.events = events;
    }

    @Transactional
    void insert(long follower, long followee) {
        follows.insert(follower, followee);                               // a duplicate RAISES here => no event below
        // Published INSIDE the transaction: an AFTER_COMMIT listener only fires for events published in a tx.
        events.publishEvent(new UserFollowedEvent(follower, followee));
    }

    @Transactional
    void remove(long follower, long followee) { follows.remove(follower, followee); }
}