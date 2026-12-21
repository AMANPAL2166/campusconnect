package com.campusconnect.social.service;

import com.campusconnect.common.exception.ApiException;
import com.campusconnect.common.ratelimit.FixedWindowLimiter;
import com.campusconnect.common.security.AuthenticatedUser;
import com.campusconnect.common.security.Role;
import com.campusconnect.common.storage.ImageDiscardedEvent;
import com.campusconnect.common.storage.ImageUploader;
import com.campusconnect.social.domain.CollabStatus;
import com.campusconnect.social.domain.Post;
import com.campusconnect.social.repository.PostRepository;
import com.campusconnect.social.web.dto.CreatePostRequest;
import com.campusconnect.social.web.dto.PostResponse;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import java.time.Duration;
import java.time.Instant;
import java.util.List;

@Service
public class PostService {

    private static final int POST_IMAGE_MAX_SIDE = 1600;

    private final PostRepository posts;
    private final PostWriter writer;
    private final PostAssembler assembler;
    private final ImageUploader images;
    private final ApplicationEventPublisher events;
    private final FixedWindowLimiter createLimiter;

    PostService(PostRepository posts, PostWriter writer, PostAssembler assembler, ImageUploader images,
                ApplicationEventPublisher events, @Value("${app.posts.max-per-hour:20}") int maxPerHour) {
        this.posts = posts; this.writer = writer; this.assembler = assembler; this.images = images; this.events = events;
        this.createLimiter = new FixedWindowLimiter(maxPerHour, Duration.ofHours(1), 50_000);
    }

    /**
     * NOT @Transactional (Phase D skeleton, finally real):
     *   1. cheap validation  2. slow image work + upload (NO db tx open)  3. one short tx (PostWriter)
     *   4. if the DB step fails, delete the uploaded object. Author = caller (JWT), never the body.
     */
    public PostResponse create(AuthenticatedUser me, CreatePostRequest req, MultipartFile image) {
        createLimiter.acquireOrThrow(String.valueOf(me.id()));
        boolean collab = Boolean.TRUE.equals(req.collabOpen());
        if (!collab && req.requiredSkills() != null && !req.requiredSkills().isEmpty()) {
            throw ApiException.badRequest("SKILLS_REQUIRE_COLLAB", "requiredSkills needs collabOpen = true");   // BEFORE any upload
        }
        String key = (image == null) ? null : images.upload(image, "posts", POST_IMAGE_MAX_SIDE);
        try {
            return writer.save(me, req, key);
        } catch (RuntimeException e) {
            images.discardQuietly(key);
            throw e;
        }
    }

    @Transactional(readOnly = true)
    public PostResponse get(long viewerId, long postId) {
        return assembler.assemble(List.of(load(postId)), viewerId).get(0);
    }

    @Transactional
    public void delete(AuthenticatedUser me, long postId) {
        Post p = load(postId);
        if (!p.getAuthorId().equals(me.id()) && me.role() != Role.ADMIN) {
            throw ApiException.forbidden("FORBIDDEN", "You can only delete your own posts");
        }
        if (posts.softDelete(postId, Instant.now()) == 0) {
            throw ApiException.notFound("RESOURCE_NOT_FOUND", "Post not found");
        }
        if (p.getImageKey() != null) events.publishEvent(new ImageDiscardedEvent(p.getImageKey()));   // deleted after commit
    }

    @Transactional
    public PostResponse setCollabStatus(AuthenticatedUser me, long postId, CollabStatus status) {
        Post p = load(postId);
        if (!p.getAuthorId().equals(me.id())) throw ApiException.forbidden("FORBIDDEN", "Only the author can change this");
        if (p.getCollabStatus() == null) throw ApiException.badRequest("NOT_A_COLLAB_POST", "This post is not a collaboration post");
        p.setCollabStatus(status);
        return assembler.assemble(List.of(p), me.id()).get(0);
    }

    private Post load(long id) {
        return posts.findById(id).orElseThrow(() -> ApiException.notFound("RESOURCE_NOT_FOUND", "Post not found"));
    }
}