package com.campusconnect.notification.service;

import com.campusconnect.common.exception.ApiException;
import com.campusconnect.common.pagination.CursorPage;
import com.campusconnect.common.pagination.Cursors;
import com.campusconnect.notification.domain.Notification;
import com.campusconnect.notification.repository.NotificationRepository;
import com.campusconnect.notification.web.dto.NotificationResponse;
import com.campusconnect.profile.api.ProfileQueryService;
import com.campusconnect.profile.api.ProfileSummary;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.*;

/** Private resource (Phase F, F6): someone else's notification is 404, never 403. */
@Service
public class NotificationService {

    /** Must match the LIMIT in NotificationRepository.countUnreadCapped. 100 means "100 or more". */
    public static final int UNREAD_CAP = 100;

    private final NotificationRepository notifications;
    private final ProfileQueryService profiles;

    NotificationService(NotificationRepository notifications, ProfileQueryService profiles) {
        this.notifications = notifications; this.profiles = profiles;
    }

    @Transactional(readOnly = true)
    public long unreadCount(long me) { return notifications.countUnreadCapped(me); }

    @Transactional(readOnly = true)
    public CursorPage<NotificationResponse> list(long me, String cursor, int limit) {
        int n = Cursors.checkLimit(limit);
        long before = Cursors.decode(cursor);
        List<Notification> fetched = notifications.findByRecipientIdAndIdLessThanOrderByIdDesc(me, before, PageRequest.of(0, n + 1));

        boolean hasMore = fetched.size() > n;
        List<Notification> rows = hasMore ? fetched.subList(0, n) : fetched;
        String next = hasMore ? Cursors.encode(rows.get(n - 1).getId()) : null;

        Set<Long> actorIds = new HashSet<>();
        for (Notification x : rows) if (x.getActorId() != null) actorIds.add(x.getActorId());
        Map<Long, ProfileSummary> actors = profiles.getSummaries(actorIds);               // ONE query for the page

        List<NotificationResponse> items = new ArrayList<>(rows.size());
        for (Notification x : rows) items.add(toResponse(x, actors));
        return new CursorPage<>(items, next);
    }

    /** Idempotent: already read is still 204. A row that is not yours (or does not exist) is 404. */
    @Transactional
    public void markRead(long me, long id) {
        int changed = notifications.markRead(id, me, now());
        if (changed == 0 && !notifications.existsByIdAndRecipientId(id, me)) {
            throw ApiException.notFound("RESOURCE_NOT_FOUND", "Notification not found");
        }
    }

    @Transactional
    public void markAllRead(long me) { notifications.markAllRead(me, now()); }

    private static Instant now() { return Instant.now().truncatedTo(ChronoUnit.MICROS); }

    private static NotificationResponse toResponse(Notification x, Map<Long, ProfileSummary> actors) {
        NotificationResponse.Actor actor = null;
        if (x.getActorId() != null) {
            ProfileSummary p = actors.get(x.getActorId());
            actor = p != null ? new NotificationResponse.Actor(p.id(), p.displayName(), p.avatarUrl())
                    : new NotificationResponse.Actor(x.getActorId(), "Deleted user", null);
        }
        NotificationResponse.Target target = x.getEntityType() == null || x.getEntityId() == null
                ? null : new NotificationResponse.Target(x.getEntityType(), x.getEntityId());
        return new NotificationResponse(x.getId(), x.getType(), actor, target, x.getReadAt() != null, x.getCreatedAt());
    }
}