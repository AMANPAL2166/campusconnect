package com.campusconnect.social.service;

import com.campusconnect.common.exception.ApiException;
import com.campusconnect.common.ratelimit.FixedWindowLimiter;
import com.campusconnect.common.security.AuthenticatedUser;
import com.campusconnect.common.security.Role;
import com.campusconnect.profile.api.SkillCatalog;
import com.campusconnect.social.domain.CollabStatus;
import com.campusconnect.social.domain.Post;
import com.campusconnect.social.repository.PostRepository;
import com.campusconnect.social.web.dto.CreatePostRequest;
import com.campusconnect.social.web.dto.PostResponse;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.time.Instant;
import java.util.LinkedHashSet;
import java.util.List;

@Service
public class PostService {

    private final PostRepository posts;
    private final SkillCatalog skillCatalog;
    private final PostAssembler assembler;
    private final FixedWindowLimiter createLimiter;

    PostService(PostRepository posts, SkillCatalog skillCatalog, PostAssembler assembler,
                @Value("${app.posts.max-per-hour:20}") int maxPerHour) {
        this.posts = posts; this.skillCatalog = skillCatalog; this.assembler = assembler;
        this.createLimiter = new FixedWindowLimiter(maxPerHour, Duration.ofHours(1), 50_000);
    }

    /**
     * One short transaction: post row + skill rows are atomic. Author = caller (JWT), never the body.
     * (When the storage branch adds image upload, the slow upload moves OUTSIDE the transaction via PostWriter, Phase D.)
     * Known gap: a user suspended in the last 15 minutes can still post until the JWT expires (Phase D trade-off).
     */
    @Transactional
    public PostResponse create(AuthenticatedUser me, CreatePostRequest req) {
        createLimiter.acquireOrThrow(String.valueOf(me.id()));

        boolean collab = Boolean.TRUE.equals(req.collabOpen());
        List<String> requested = req.requiredSkills() == null ? List.of() : req.requiredSkills();
        if (!collab && !requested.isEmpty()) {
            throw ApiException.badRequest("SKILLS_REQUIRE_COLLAB", "requiredSkills needs collabOpen = true");
        }

        Post post = posts.saveAndFlush(new Post(me.id(), req.type(), req.content().trim(),
                collab ? CollabStatus.OPEN : null));
        for (Long skillId : new LinkedHashSet<>(skillCatalog.resolveOrCreate(requested).values())) {
            posts.addSkill(post.getId(), skillId);
        }
        return assembler.assemble(List.of(post), me.id()).get(0);
    }

    @Transactional(readOnly = true)
    public PostResponse get(long viewerId, long postId) {
        return assembler.assemble(List.of(load(postId)), viewerId).get(0);
    }

    /**
     * Posts are public to the campus, so "not yours" is 403 (not 404, Phase F rule).
     * A deleted post is 404, including the second DELETE of the same post.
     */
    @Transactional
    public void delete(AuthenticatedUser me, long postId) {
        Post p = load(postId);
        if (!p.getAuthorId().equals(me.id()) && me.role() != Role.ADMIN) {
            throw ApiException.forbidden("FORBIDDEN", "You can only delete your own posts");
        }
        if (posts.softDelete(postId, Instant.now()) == 0) {      // someone deleted it between our read and write
            throw ApiException.notFound("RESOURCE_NOT_FOUND", "Post not found");
        }
        // Image cleanup (after commit) and the purge job come later (Phase E, E6).
    }

    @Transactional
    public PostResponse setCollabStatus(AuthenticatedUser me, long postId, CollabStatus status) {
        Post p = load(postId);
        if (!p.getAuthorId().equals(me.id())) throw ApiException.forbidden("FORBIDDEN", "Only the author can change this");
        if (p.getCollabStatus() == null) throw ApiException.badRequest("NOT_A_COLLAB_POST", "This post is not a collaboration post");
        p.setCollabStatus(status);                               // idempotent PUT; dirty checking writes it at commit
        return assembler.assemble(List.of(p), me.id()).get(0);
    }

    private Post load(long id) {
        return posts.findById(id).orElseThrow(() -> ApiException.notFound("RESOURCE_NOT_FOUND", "Post not found"));
    }
}