package com.campusconnect.social.service;

import com.campusconnect.common.exception.ApiException;
import com.campusconnect.common.pagination.CursorPage;
import com.campusconnect.common.pagination.Cursors;
import com.campusconnect.common.ratelimit.FixedWindowLimiter;
import com.campusconnect.profile.api.ProfileQueryService;
import com.campusconnect.profile.api.ProfileSummary;
import com.campusconnect.social.api.event.UserFollowedEvent;
import com.campusconnect.social.repository.FollowRepository;
import com.campusconnect.social.repository.PostRepository;
import com.campusconnect.social.web.dto.SocialStatsResponse;
import com.campusconnect.social.web.dto.UserListItem;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.util.*;

/**
 * NOT @Transactional at class level: follow() must catch the duplicate-key error AFTER the writer's
 * transaction has ended. Read methods carry their own readOnly transaction.
 */
@Service
public class FollowService {

    private final FollowWriter writer;
    private final FollowRepository follows;
    private final PostRepository posts;
    private final ProfileQueryService profiles;
    private final ApplicationEventPublisher events;
    private final FixedWindowLimiter followLimiter;

    FollowService(FollowWriter writer, FollowRepository follows, PostRepository posts,
                  ProfileQueryService profiles, ApplicationEventPublisher events,
                  @Value("${app.follows.max-per-hour:200}") int maxPerHour) {
        this.writer = writer; this.follows = follows; this.posts = posts;
        this.profiles = profiles; this.events = events;
        this.followLimiter = new FixedWindowLimiter(maxPerHour, Duration.ofHours(1), 50_000);
    }

    /** Idempotent: following twice is success twice. The event fires only for the call that really inserted. */
    public void follow(long me, long target) {
        if (me == target) throw ApiException.badRequest("CANNOT_FOLLOW_SELF", "You cannot follow yourself");
        followLimiter.acquireOrThrow(String.valueOf(me));
        requireUser(target);     // FIRST: otherwise a missing-user FK error would look like "already following" (Phase E trap)

        boolean created;
        try {
            writer.insert(me, target);
            created = true;
        } catch (DataIntegrityViolationException e) {
            if (!isDuplicateFollow(e)) throw e;     // FK / CHECK problems must NOT be hidden as success
            created = false;                        // lost the race or a retry: the goal state is already true
        }
        if (created) events.publishEvent(new UserFollowedEvent(me, target));
    }

    public void unfollow(long me, long target) {
        requireUser(target);
        writer.remove(me, target);                  // not following: 0 rows, still success
    }

    @Transactional(readOnly = true)
    public CursorPage<UserListItem> followers(long viewerId, long userId, String cursor, int limit) {
        int n = Cursors.checkLimit(limit);
        long before = Cursors.decode(cursor);
        requireUser(userId);
        return toPage(viewerId, follows.findFollowerIds(userId, before, PageRequest.of(0, n + 1)), n);
    }

    @Transactional(readOnly = true)
    public CursorPage<UserListItem> following(long viewerId, long userId, String cursor, int limit) {
        int n = Cursors.checkLimit(limit);
        long before = Cursors.decode(cursor);
        requireUser(userId);
        return toPage(viewerId, follows.findFollowingIds(userId, before, PageRequest.of(0, n + 1)), n);
    }

    @Transactional(readOnly = true)
    public SocialStatsResponse stats(long viewerId, long userId) {
        requireUser(userId);
        boolean iFollow = viewerId != userId && !follows.findFollowedAmong(viewerId, List.of(userId)).isEmpty();
        return new SocialStatsResponse(follows.countByIdFolloweeId(userId), follows.countByIdFollowerId(userId),
                posts.countByAuthorId(userId), new SocialStatsResponse.Viewer(iFollow));
    }

    // ---- helpers ----
    private CursorPage<UserListItem> toPage(long viewerId, List<Long> ids, int n) {
        boolean hasMore = ids.size() > n;
        List<Long> pageIds = hasMore ? ids.subList(0, n) : ids;
        String next = hasMore ? Cursors.encode(pageIds.get(n - 1)) : null;
        if (pageIds.isEmpty()) return new CursorPage<>(List.of(), null);

        Map<Long, ProfileSummary> summaries = profiles.getSummaries(pageIds);                    // 1 query
        Set<Long> iFollow = new HashSet<>(follows.findFollowedAmong(viewerId, pageIds));         // 1 query
        List<UserListItem> items = new ArrayList<>(pageIds.size());
        for (Long id : pageIds) {
            ProfileSummary p = summaries.get(id);
            if (p == null) continue;                                                             // anonymized later: skip, cursor unaffected
            items.add(new UserListItem(p.id(), p.displayName(), p.avatarUrl(), p.department(), iFollow.contains(id)));
        }
        return new CursorPage<>(items, next);
    }

    private void requireUser(long userId) {
        if (profiles.getSummaries(Set.of(userId)).isEmpty()) {
            throw ApiException.notFound("RESOURCE_NOT_FOUND", "User not found");
        }
    }

    private static boolean isDuplicateFollow(DataIntegrityViolationException e) {
        String msg = e.getMostSpecificCause().getMessage();   // MySQL: Duplicate entry '1-2' for key 'follows.PRIMARY'
        return msg != null && msg.contains("PRIMARY");
    }
}