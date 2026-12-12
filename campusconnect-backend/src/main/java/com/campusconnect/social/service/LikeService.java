package com.campusconnect.social.service;

import com.campusconnect.common.exception.ApiException;
import com.campusconnect.social.domain.Post;
import com.campusconnect.social.repository.PostRepository;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;

/** NOT @Transactional: the duplicate-key error must be caught AFTER the writer's transaction has ended. */
@Service
public class LikeService {

    private final LikeWriter writer;
    private final PostRepository posts;

    LikeService(LikeWriter writer, PostRepository posts) { this.writer = writer; this.posts = posts; }

    public void like(long me, long postId) {
        Post post = requirePost(postId);             // FIRST: a missing post must be 404, not "already liked"
        try {
            writer.insert(postId, me, post.getAuthorId());
        } catch (DataIntegrityViolationException e) {
            if (!isDuplicateLike(e)) throw e;        // FK problems must NOT be hidden as success
        }
    }

    public void unlike(long me, long postId) {
        requirePost(postId);
        writer.remove(postId, me);
    }

    private Post requirePost(long id) {
        return posts.findById(id).orElseThrow(() -> ApiException.notFound("RESOURCE_NOT_FOUND", "Post not found"));
    }

    private static boolean isDuplicateLike(DataIntegrityViolationException e) {
        String msg = e.getMostSpecificCause().getMessage();
        return msg != null && msg.contains("PRIMARY");
    }
}