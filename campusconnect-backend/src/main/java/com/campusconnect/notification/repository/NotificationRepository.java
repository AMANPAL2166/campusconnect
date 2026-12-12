package com.campusconnect.notification.repository;

import com.campusconnect.notification.domain.Notification;
import com.campusconnect.notification.domain.NotificationType;
import com.campusconnect.notification.domain.TargetType;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.*;
import org.springframework.data.repository.query.Param;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.List;

public interface NotificationRepository extends JpaRepository<Notification, Long> {

    // List. Plan: idx_notif_recipient (recipient_id, id), backwards, already ordered.
    List<Notification> findByRecipientIdAndIdLessThanOrderByIdDesc(Long recipientId, Long before, Pageable page);

    /**
     * The poll. Counts at most 100 rows, so the work is bounded even for a user with 50,000 unread.
     * Plan: idx_notif_unread (recipient_id, read_at), covering. KEEP "100" in sync with NotificationService.UNREAD_CAP.
     */
    @Query(value = "SELECT COUNT(*) FROM (SELECT 1 FROM notifications "
            + "WHERE recipient_id = :me AND read_at IS NULL LIMIT 100) t", nativeQuery = true)
    long countUnreadCapped(@Param("me") Long me);

    /** Compare-and-set: 1 only for the call that really flips unread -> read, and only for the OWNER's row. */
    @Modifying(clearAutomatically = true)
    @Query("update Notification n set n.readAt = :now where n.id = :id and n.recipientId = :me and n.readAt is null")
    int markRead(@Param("id") Long id, @Param("me") Long me, @Param("now") Instant now);

    @Modifying(clearAutomatically = true)
    @Query("update Notification n set n.readAt = :now where n.recipientId = :me and n.readAt is null")
    int markAllRead(@Param("me") Long me, @Param("now") Instant now);

    boolean existsByIdAndRecipientId(Long id, Long recipientId);

    // Duplicate suppression (like -> unlike -> like). Scans only THIS recipient's unread entries via idx_notif_unread.
    boolean existsByRecipientIdAndActorIdAndTypeAndEntityTypeAndEntityIdAndReadAtIsNull(
            Long recipientId, Long actorId, NotificationType type, TargetType entityType, Long entityId);

    /** One small batch per call (own transaction), so a big purge never holds long locks. Plan: idx_notif_created range. */
    @Transactional
    @Modifying
    @Query(value = "DELETE FROM notifications WHERE created_at < :cutoff LIMIT :batch", nativeQuery = true)
    int deleteBatchOlderThan(@Param("cutoff") Instant cutoff, @Param("batch") int batch);
}