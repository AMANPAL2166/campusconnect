package com.campusconnect.notification.service;

import com.campusconnect.collaboration.api.event.CollabDecidedEvent;
import com.campusconnect.collaboration.api.event.CollabRequestedEvent;
import com.campusconnect.notification.domain.NotificationType;
import com.campusconnect.notification.domain.TargetType;
import com.campusconnect.social.api.event.CommentAddedEvent;
import com.campusconnect.social.api.event.PostLikedEvent;
import com.campusconnect.social.api.event.UserFollowedEvent;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class NotificationEventListenerTest {

    private final NotificationRecorder recorder = mock(NotificationRecorder.class);
    private final NotificationEventListener listener = new NotificationEventListener(recorder);

    @Test
    void follow_notifiesTheFollowee_andSuppressesDuplicates() {
        listener.onFollowed(new UserFollowedEvent(1, 2));
        verify(recorder).record(2L, 1L, NotificationType.NEW_FOLLOWER, TargetType.USER, 1L, true);
    }

    @Test
    void like_notifiesThePostAuthor_andSuppressesDuplicates() {
        listener.onLiked(new PostLikedEvent(1, 50, 2));
        verify(recorder).record(2L, 1L, NotificationType.POST_LIKED, TargetType.POST, 50L, true);
    }

    @Test
    void comment_notifiesThePostAuthor_everyTime() {
        listener.onCommented(new CommentAddedEvent(9, 1, 50, 2));
        verify(recorder).record(2L, 1L, NotificationType.COMMENT_ADDED, TargetType.POST, 50L, false);
    }

    @Test
    void collabRequested_notifiesTheAuthor() {
        listener.onCollabRequested(new CollabRequestedEvent(7, 50, 1, 2));
        verify(recorder).record(2L, 1L, NotificationType.COLLAB_REQUESTED, TargetType.POST, 50L, false);
    }

    @Test
    void collabDecision_notifiesTheRequester_withTheRightType() {
        listener.onCollabDecided(new CollabDecidedEvent(7, 50, 1, 2, CollabDecidedEvent.Decision.ACCEPTED));
        listener.onCollabDecided(new CollabDecidedEvent(8, 50, 1, 2, CollabDecidedEvent.Decision.REJECTED));
        verify(recorder).record(1L, 2L, NotificationType.COLLAB_ACCEPTED, TargetType.POST, 50L, false);
        verify(recorder).record(1L, 2L, NotificationType.COLLAB_REJECTED, TargetType.POST, 50L, false);
    }

    @Test
    void aFailingRecorder_neverBreaksTheUsersAction() {
        doThrow(new RuntimeException("db down")).when(recorder).record(anyLong(), any(), any(), any(), any(), anyBoolean());
        assertThatCode(() -> listener.onLiked(new PostLikedEvent(1, 50, 2))).doesNotThrowAnyException();
        assertThatCode(() -> listener.onFollowed(new UserFollowedEvent(1, 2))).doesNotThrowAnyException();
    }
}