
package com.campusconnect.social.service;

import com.campusconnect.common.security.AuthenticatedUser;
import com.campusconnect.profile.api.SkillCatalog;
import com.campusconnect.social.domain.CollabStatus;
import com.campusconnect.social.domain.Post;
import com.campusconnect.social.repository.PostRepository;
import com.campusconnect.social.web.dto.CreatePostRequest;
import com.campusconnect.social.web.dto.PostResponse;

import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.util.LinkedHashSet;
import java.util.List;

/**
 * Separate bean => a REAL short transaction (Phase D).
 * The image is already stored by the time we get here.
 */
@Component
class PostWriter {

    private final PostRepository posts;
    private final SkillCatalog skillCatalog;
    private final PostAssembler assembler;

    PostWriter(
            PostRepository posts,
            SkillCatalog skillCatalog,
            PostAssembler assembler
    ) {
        this.posts = posts;
        this.skillCatalog = skillCatalog;
        this.assembler = assembler;
    }

    @Transactional
    PostResponse save(
            AuthenticatedUser me,
            CreatePostRequest req,
            String imageKey
    ) {
        boolean collab = Boolean.TRUE.equals(req.collabOpen());

        List<String> requested =
                req.requiredSkills() == null
                        ? List.of()
                        : req.requiredSkills();

        Post post = posts.saveAndFlush(
                new Post(
                        me.id(),
                        req.type(),
                        req.content().trim(),
                        collab ? CollabStatus.OPEN : null
                )
        );

        for (Long skillId : new LinkedHashSet<>(
                skillCatalog.resolveOrCreate(requested).values()
        )) {
            posts.addSkill(post.getId(), skillId);
        }

        return assembler.assemble(
                List.of(post),
                me.id()
        ).get(0);
    }
}
