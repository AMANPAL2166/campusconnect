package com.campusconnect.social.service;

import com.campusconnect.common.exception.ApiException;
import com.campusconnect.common.pagination.CursorPage;
import com.campusconnect.common.pagination.Cursors;
import com.campusconnect.common.ratelimit.FixedWindowLimiter;
import com.campusconnect.common.security.AuthenticatedUser;
import com.campusconnect.common.security.Role;
import com.campusconnect.profile.api.ProfileQueryService;
import com.campusconnect.profile.api.ProfileSummary;
import com.campusconnect.social.api.event.CommentAddedEvent;
import com.campusconnect.social.domain.Comment;
import com.campusconnect.social.domain.Post;
import com.campusconnect.social.repository.CommentRepository;
import com.campusconnect.social.repository.PostRepository;
import com.campusconnect.social.web.dto.CommentResponse;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.time.Instant;
import java.util.*;

@Service
public class CommentService {

    private final CommentRepository comments;
    private final PostRepository posts;
    private final ProfileQueryService profiles;
    private final ApplicationEventPublisher events;
    private final FixedWindowLimiter createLimiter;

    CommentService(CommentRepository comments, PostRepository posts, ProfileQueryService profiles,
                   ApplicationEventPublisher events, @Value("${app.comments.max-per-hour:60}") int maxPerHour) {
        this.comments = comments; this.posts = posts; this.profiles = profiles; this.events = events;
        this.createLimiter = new FixedWindowLimiter(maxPerHour, Duration.ofHours(1), 50_000);
    }

    /** Author = caller (JWT). The event is published inside the tx; the future listener runs AFTER_COMMIT (Phase C, C3). */
    @Transactional
    public CommentResponse create(AuthenticatedUser me, long postId, String content) {
        createLimiter.acquireOrThrow(String.valueOf(me.id()));
        Post post = requirePost(postId);
        Comment c = comments.saveAndFlush(new Comment(postId, me.id(), content.trim()));
        if (!post.getAuthorId().equals(me.id())) {
            events.publishEvent(new CommentAddedEvent(c.getId(), me.id(), postId, post.getAuthorId()));
        }
        return toResponses(List.of(c), me, post.getAuthorId()).get(0);
    }

    /** Oldest first: a conversation reads top to bottom. Cursor = "after this comment id". */
    @Transactional(readOnly = true)
    public CursorPage<CommentResponse> list(AuthenticatedUser me, long postId, String cursor, int limit) {
        int n = Cursors.checkLimit(limit);
        long after = Cursors.decode(cursor);
        Post post = requirePost(postId);

        List<Comment> rows = comments.findByPostIdAndIdGreaterThanOrderByIdAsc(postId, after, PageRequest.of(0, n + 1));
        boolean hasMore = rows.size() > n;
        List<Comment> pageRows = hasMore ? rows.subList(0, n) : rows;
        String next = hasMore ? Cursors.encode(pageRows.get(n - 1).getId()) : null;
        return new CursorPage<>(toResponses(pageRows, me, post.getAuthorId()), next);
    }

    /**
     * Allowed: the comment's author, the POST's author (light moderation on their own post), or an ADMIN.
     * Posts are public to the campus, so "not allowed" is 403 (Phase F rule).
     */
    @Transactional
    public void delete(AuthenticatedUser me, long commentId) {
        Comment c = comments.findById(commentId)
                .orElseThrow(() -> ApiException.notFound("RESOURCE_NOT_FOUND", "Comment not found"));
        Post post = posts.findById(c.getPostId())
                .orElseThrow(() -> ApiException.notFound("RESOURCE_NOT_FOUND", "Comment not found"));
        if (!canDelete(me, c, post.getAuthorId())) {
            throw ApiException.forbidden("FORBIDDEN", "You cannot delete this comment");
        }
        if (comments.softDelete(commentId, Instant.now()) == 0) {
            throw ApiException.notFound("RESOURCE_NOT_FOUND", "Comment not found");   // lost a race with another delete
        }
    }

    // ---- helpers ----
    private static boolean canDelete(AuthenticatedUser me, Comment c, long postAuthorId) {
        return c.getAuthorId().equals(me.id()) || postAuthorId == me.id() || me.role() == Role.ADMIN;
    }

    /** One batched author lookup for the whole page (no N+1). */
    private List<CommentResponse> toResponses(List<Comment> rows, AuthenticatedUser me, long postAuthorId) {
        Set<Long> authorIds = new HashSet<>();
        for (Comment c : rows) authorIds.add(c.getAuthorId());
        Map<Long, ProfileSummary> authors = profiles.getSummaries(authorIds);

        List<CommentResponse> out = new ArrayList<>(rows.size());
        for (Comment c : rows) {
            ProfileSummary a = authors.getOrDefault(c.getAuthorId(), new ProfileSummary(c.getAuthorId(), "Deleted user", null, null));
            out.add(new CommentResponse(c.getId(), c.getPostId(),
                    new CommentResponse.Author(a.id(), a.displayName(), a.avatarUrl()),
                    c.getContent(), new CommentResponse.Viewer(canDelete(me, c, postAuthorId)), c.getCreatedAt()));
        }
        return out;
    }

    private Post requirePost(long id) {
        return posts.findById(id).orElseThrow(() -> ApiException.notFound("RESOURCE_NOT_FOUND", "Post not found"));
    }
}