package com.campusconnect.social.service;

import com.campusconnect.common.exception.ApiException;
import com.campusconnect.social.api.event.PostLikedEvent;
import com.campusconnect.social.domain.Post;
import com.campusconnect.social.repository.PostRepository;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;

/** NOT @Transactional: the duplicate-key error must be caught AFTER the writer's transaction has ended. */
@Service
public class LikeService {

    private final LikeWriter writer;
    private final PostRepository posts;
    private final ApplicationEventPublisher events;

    LikeService(LikeWriter writer, PostRepository posts, ApplicationEventPublisher events) {
        this.writer = writer; this.posts = posts; this.events = events;
    }

    /** Idempotent. The event fires only for the call that really inserted, and never for your own post. */
    public void like(long me, long postId) {
        Post post = requirePost(postId);              // FIRST: a missing post must be 404, not mistaken for "already liked"
        boolean created;
        try {
            writer.insert(postId, me);
            created = true;
        } catch (DataIntegrityViolationException e) {
            if (!isDuplicateLike(e)) throw e;         // FK problems must NOT be hidden as success
            created = false;
        }
        if (created && !post.getAuthorId().equals(me)) {
            events.publishEvent(new PostLikedEvent(me, postId, post.getAuthorId()));
        }
    }

    public void unlike(long me, long postId) {
        requirePost(postId);
        writer.remove(postId, me);                    // not liked: 0 rows, still success
    }

    private Post requirePost(long id) {               // @SQLRestriction: a soft-deleted post is "not found"
        return posts.findById(id).orElseThrow(() -> ApiException.notFound("RESOURCE_NOT_FOUND", "Post not found"));
    }

    private static boolean isDuplicateLike(DataIntegrityViolationException e) {
        String msg = e.getMostSpecificCause().getMessage();   // MySQL: Duplicate entry '5-9' for key 'post_likes.PRIMARY'
        return msg != null && msg.contains("PRIMARY");
    }
}