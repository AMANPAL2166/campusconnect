package com.campusconnect.collaboration.service;

import com.campusconnect.collaboration.api.event.CollabDecidedEvent;
import com.campusconnect.collaboration.domain.CollabRequest;
import com.campusconnect.collaboration.domain.RequestStatus;
import com.campusconnect.collaboration.repository.CollaborationRequestRepository;
import com.campusconnect.collaboration.web.dto.*;
import com.campusconnect.common.exception.ApiException;
import com.campusconnect.common.pagination.CursorPage;
import com.campusconnect.common.pagination.Cursors;
import com.campusconnect.common.ratelimit.FixedWindowLimiter;
import com.campusconnect.profile.api.ProfileQueryService;
import com.campusconnect.profile.api.ProfileSummary;
import com.campusconnect.social.api.PostBrief;
import com.campusconnect.social.api.PostQueryService;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.PessimisticLockingFailureException;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.*;
import java.util.function.ToLongFunction;

/**
 * NOT @Transactional at class level: create() must catch the duplicate-key error AFTER the writer's transaction ended.
 * Every other public method carries its own transaction.
 *
 * Authorization rule (Phase F, F6): requests are PRIVATE, so "not yours" is 404, never 403.
 */
@Service
public class CollaborationService {

    private static final int MAX_ATTEMPTS = 3;

    private final CollabRequestWriter writer;
    private final CollaborationRequestRepository requests;
    private final PostQueryService postQueries;
    private final ProfileQueryService profiles;
    private final ApplicationEventPublisher events;
    private final FixedWindowLimiter createLimiter;

    CollaborationService(CollabRequestWriter writer, CollaborationRequestRepository requests,
                         PostQueryService postQueries, ProfileQueryService profiles, ApplicationEventPublisher events,
                         @Value("${app.collab.max-requests-per-hour:30}") int maxPerHour) {
        this.writer = writer; this.requests = requests; this.postQueries = postQueries;
        this.profiles = profiles; this.events = events;
        this.createLimiter = new FixedWindowLimiter(maxPerHour, Duration.ofHours(1), 50_000);
    }

    // ------------------------------------------------------------------ create
    public CollabRequestResponse create(long me, long postId, String rawMessage) {
        createLimiter.acquireOrThrow(String.valueOf(me));

        PostBrief post = postQueries.find(postId)
                .orElseThrow(() -> ApiException.notFound("RESOURCE_NOT_FOUND", "Post not found"));
        if (post.collabStatus() == null) {
            throw ApiException.badRequest("NOT_A_COLLAB_POST", "This post is not a collaboration post");
        }
        if (!"OPEN".equals(post.collabStatus())) {
            throw ApiException.conflict("COLLAB_CLOSED", "The author is no longer accepting requests");
        }
        if (post.authorId() == me) {      // the database cannot compare with posts.author_id, so the service does (Phase E)
            throw ApiException.badRequest("CANNOT_REQUEST_OWN_POST", "You cannot request to join your own post");
        }
        if (requests.existsByPostIdAndRequesterIdAndStatus(postId, me, RequestStatus.REJECTED)) {
            throw ApiException.conflict("REQUEST_REJECTED_BEFORE", "Your earlier request on this post was declined");
        }

        String message = (rawMessage == null || rawMessage.isBlank()) ? null : rawMessage.trim();
        for (int attempt = 1; ; attempt++) {
            try {
                CollabRequest r = writer.create(postId, me, message, post.authorId());
                return response(r, RequestStatus.PENDING, null);
            } catch (DataIntegrityViolationException e) {
                if (isLiveRequestDuplicate(e)) {
                    throw ApiException.conflict("ALREADY_REQUESTED", "You already have an active request on this post");
                }
                throw e;                                   // FK / CHECK problems must NOT be reported as "duplicate"
            } catch (PessimisticLockingFailureException e) {
                // InnoDB picked us as a deadlock victim (parallel duplicate inserts). Our tx was rolled back,
                // so retrying is safe: the retry will either insert, or hit the duplicate and become a 409.
                if (attempt >= MAX_ATTEMPTS) throw e;
            }
        }
    }

    // ------------------------------------------------------------------ decide
    @Transactional
    public CollabRequestResponse accept(long me, long requestId) {
        CollabRequest r = requireRequest(requestId);
        long authorId = requireAuthor(me, r);
        return decide(r, RequestStatus.ACCEPTED, authorId);
    }

    @Transactional
    public CollabRequestResponse reject(long me, long requestId) {
        CollabRequest r = requireRequest(requestId);
        long authorId = requireAuthor(me, r);
        return decide(r, RequestStatus.REJECTED, authorId);
    }

    @Transactional
    public CollabRequestResponse cancel(long me, long requestId) {
        CollabRequest r = requireRequest(requestId);
        if (!r.getRequesterId().equals(me)) throw notFound("Request not found");   // private: do not confirm it exists
        return decide(r, RequestStatus.CANCELLED, 0);
    }

    /** The post's author, or 404. A deleted post also means 404: there is nothing left to decide on. */
    private long requireAuthor(long me, CollabRequest r) {
        PostBrief post = postQueries.find(r.getPostId()).orElseThrow(() -> notFound("Request not found"));
        if (post.authorId() != me) throw notFound("Request not found");
        return post.authorId();
    }

    private CollabRequestResponse decide(CollabRequest r, RequestStatus to, long postAuthorId) {
        Instant now = Instant.now().truncatedTo(ChronoUnit.MICROS);   // DATETIME(6) keeps microseconds
        if (requests.decide(r.getId(), to, now) == 0) {
            // Someone else got there first (or it was already decided). The scalar query shows the winner's status.
            RequestStatus current = requests.findStatus(r.getId()).orElse(null);
            throw ApiException.conflict("REQUEST_NOT_PENDING", "This request is no longer pending")
                    .with("currentStatus", current == null ? "UNKNOWN" : current.name());
        }
        if (to == RequestStatus.ACCEPTED || to == RequestStatus.REJECTED) {
            events.publishEvent(new CollabDecidedEvent(r.getId(), r.getPostId(), r.getRequesterId(), postAuthorId,
                    to == RequestStatus.ACCEPTED ? CollabDecidedEvent.Decision.ACCEPTED : CollabDecidedEvent.Decision.REJECTED));
        }
        // V2: on ACCEPTED, add the project member HERE, inside this same transaction (Phase C, Flow 3).
        return response(r, to, now);
    }

    // ------------------------------------------------------------------ lists
    @Transactional(readOnly = true)
    public CursorPage<InboxItem> inbox(long me, long postId, RequestStatus status, String cursor, int limit) {
        int n = Cursors.checkLimit(limit);
        long before = Cursors.decode(cursor);
        if (postQueries.find(postId).filter(p -> p.authorId() == me).isEmpty()) {
            throw notFound("Post not found");                      // not the author => same answer as "no such post"
        }
        Pageable page = PageRequest.of(0, n + 1);
        List<CollabRequest> fetched = status == null
                ? requests.findByPostIdAndIdLessThanOrderByIdDesc(postId, before, page)
                : requests.findByPostIdAndStatusAndIdLessThanOrderByIdDesc(postId, status, before, page);
        Window<CollabRequest> w = window(fetched, n, CollabRequest::getId);

        Set<Long> userIds = new HashSet<>();
        for (CollabRequest r : w.rows()) userIds.add(r.getRequesterId());
        Map<Long, ProfileSummary> people = profiles.getSummaries(userIds);          // 1 query
        Map<Long, List<String>> skills = profiles.getSkills(userIds);               // 1 query

        List<InboxItem> items = new ArrayList<>(w.rows().size());
        for (CollabRequest r : w.rows()) {
            ProfileSummary p = people.getOrDefault(r.getRequesterId(),
                    new ProfileSummary(r.getRequesterId(), "Deleted user", null, null));
            items.add(new InboxItem(r.getId(), r.getStatus(), r.getMessage(),
                    new InboxItem.Requester(p.id(), p.displayName(), p.avatarUrl(), p.department(),
                            skills.getOrDefault(r.getRequesterId(), List.of())),
                    r.getCreatedAt(), r.getDecidedAt()));
        }
        return new CursorPage<>(items, w.next());
    }

    @Transactional(readOnly = true)
    public CursorPage<MyRequestItem> mine(long me, RequestStatus status, String cursor, int limit) {
        int n = Cursors.checkLimit(limit);
        long before = Cursors.decode(cursor);
        Pageable page = PageRequest.of(0, n + 1);
        List<CollabRequest> fetched = status == null
                ? requests.findByRequesterIdAndIdLessThanOrderByIdDesc(me, before, page)
                : requests.findByRequesterIdAndStatusAndIdLessThanOrderByIdDesc(me, status, before, page);
        Window<CollabRequest> w = window(fetched, n, CollabRequest::getId);

        Set<Long> postIds = new HashSet<>();
        for (CollabRequest r : w.rows()) postIds.add(r.getPostId());
        Map<Long, PostBrief> posts = postQueries.findAll(postIds);                  // 1 query
        Set<Long> authorIds = new HashSet<>();
        posts.values().forEach(p -> authorIds.add(p.authorId()));
        Map<Long, ProfileSummary> authors = profiles.getSummaries(authorIds);       // 1 query

        List<MyRequestItem> items = new ArrayList<>(w.rows().size());
        for (CollabRequest r : w.rows()) {
            PostBrief p = posts.get(r.getPostId());
            MyRequestItem.PostRef ref = null;
            if (p != null) {
                ProfileSummary a = authors.get(p.authorId());
                ref = new MyRequestItem.PostRef(p.id(), p.authorId(), a == null ? "Deleted user" : a.displayName(),
                        p.contentPreview(), p.collabStatus());
            }
            items.add(new MyRequestItem(r.getId(), r.getStatus(), r.getMessage(), ref, r.getCreatedAt(), r.getDecidedAt()));
        }
        return new CursorPage<>(items, w.next());
    }

    // ------------------------------------------------------------------ helpers
    private CollabRequest requireRequest(long id) {
        return requests.findById(id).orElseThrow(() -> notFound("Request not found"));
    }

    private static ApiException notFound(String msg) { return ApiException.notFound("RESOURCE_NOT_FOUND", msg); }

    private static CollabRequestResponse response(CollabRequest r, RequestStatus status, Instant decidedAt) {
        return new CollabRequestResponse(r.getId(), r.getPostId(), status, r.getMessage(), r.getCreatedAt(), decidedAt);
    }

    private static boolean isLiveRequestDuplicate(DataIntegrityViolationException e) {
        String msg = e.getMostSpecificCause().getMessage();   // MySQL: Duplicate entry '5-9-1' for key '...uk_collab_active'
        return msg != null && msg.contains("uk_collab_active");
    }

    private record Window<T>(List<T> rows, String next) {}

    /** limit+1 trick (Phase E): the extra row only says "there is a next page", it is never returned. */
    private static <T> Window<T> window(List<T> fetched, int n, ToLongFunction<T> idOf) {
        boolean hasMore = fetched.size() > n;
        List<T> rows = hasMore ? fetched.subList(0, n) : fetched;
        return new Window<>(rows, hasMore ? Cursors.encode(idOf.applyAsLong(rows.get(n - 1))) : null);
    }
}