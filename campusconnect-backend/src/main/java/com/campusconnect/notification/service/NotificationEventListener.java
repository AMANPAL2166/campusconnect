package com.campusconnect.notification.service;

import com.campusconnect.collaboration.api.event.CollabDecidedEvent;
import com.campusconnect.collaboration.api.event.CollabRequestedEvent;
import com.campusconnect.notification.domain.NotificationType;
import com.campusconnect.notification.domain.TargetType;
import com.campusconnect.social.api.event.CommentAddedEvent;
import com.campusconnect.social.api.event.PostLikedEvent;
import com.campusconnect.social.api.event.UserFollowedEvent;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

/**
 * Deliberately NOT @Transactional, and every handler swallows failures:
 * a lost notification is acceptable (Phase C, C3), a failed like/comment/request because of one is not.
 * The try/catch lives HERE, outside the recorder's transaction, so a failed insert cannot leak
 * an UnexpectedRollbackException into the user's request.
 *
 * Events published OUTSIDE a transaction are ignored by AFTER_COMMIT. Every publisher must publish inside one.
 */
@Component
class NotificationEventListener {

    private static final Logger log = LoggerFactory.getLogger(NotificationEventListener.class);
    private final NotificationRecorder recorder;

    NotificationEventListener(NotificationRecorder recorder) { this.recorder = recorder; }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    void onFollowed(UserFollowedEvent e) {
        safely(() -> recorder.record(e.followeeId(), e.followerId(),
                NotificationType.NEW_FOLLOWER, TargetType.USER, e.followerId(), true));
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    void onLiked(PostLikedEvent e) {
        safely(() -> recorder.record(e.postAuthorId(), e.likerId(),
                NotificationType.POST_LIKED, TargetType.POST, e.postId(), true));
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    void onCommented(CommentAddedEvent e) {
        // Every comment is a distinct fact: no suppression.
        safely(() -> recorder.record(e.postAuthorId(), e.commenterId(),
                NotificationType.COMMENT_ADDED, TargetType.POST, e.postId(), false));
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    void onCollabRequested(CollabRequestedEvent e) {
        safely(() -> recorder.record(e.postAuthorId(), e.requesterId(),
                NotificationType.COLLAB_REQUESTED, TargetType.POST, e.postId(), false));
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    void onCollabDecided(CollabDecidedEvent e) {
        NotificationType type = e.decision() == CollabDecidedEvent.Decision.ACCEPTED
                ? NotificationType.COLLAB_ACCEPTED : NotificationType.COLLAB_REJECTED;
        safely(() -> recorder.record(e.requesterId(), e.postAuthorId(), type, TargetType.POST, e.postId(), false));
    }

    private void safely(Runnable action) {
        try {
            action.run();
        } catch (RuntimeException ex) {
            log.warn("Notification could not be recorded: {}", ex.getClass().getSimpleName());   // never the payload
        }
    }
}