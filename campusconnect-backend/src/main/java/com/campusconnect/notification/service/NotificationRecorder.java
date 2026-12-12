package com.campusconnect.notification.service;

import com.campusconnect.notification.domain.Notification;
import com.campusconnect.notification.domain.NotificationType;
import com.campusconnect.notification.domain.TargetType;
import com.campusconnect.notification.repository.NotificationRepository;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * REQUIRES_NEW: by the time the AFTER_COMMIT listener runs, the original transaction's resources are still
 * bound to the thread. Without a NEW transaction, this insert would silently never commit (Phase C gotcha).
 * Failures are handled by the CALLER (listener), outside this transaction boundary.
 */
@Component
class NotificationRecorder {

    private final NotificationRepository notifications;

    NotificationRecorder(NotificationRepository notifications) { this.notifications = notifications; }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    void record(long recipientId, Long actorId, NotificationType type, TargetType targetType, Long targetId,
                boolean suppressDuplicate) {
        if (actorId != null && actorId == recipientId) return;          // defensive: never notify people about themselves
        if (suppressDuplicate && notifications
                .existsByRecipientIdAndActorIdAndTypeAndEntityTypeAndEntityIdAndReadAtIsNull(
                        recipientId, actorId, type, targetType, targetId)) {
            return;                                                      // an identical UNREAD one already waits
        }
        notifications.save(new Notification(recipientId, actorId, type, targetType, targetId));
    }
}