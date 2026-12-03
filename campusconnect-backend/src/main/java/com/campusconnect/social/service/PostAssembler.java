package com.campusconnect.social.service;

import com.campusconnect.profile.api.ProfileQueryService;
import com.campusconnect.profile.api.ProfileSummary;
import com.campusconnect.profile.api.SkillCatalog;
import com.campusconnect.social.domain.Post;
import com.campusconnect.social.repository.PostRepository;
import com.campusconnect.social.repository.PostSkillRow;
import com.campusconnect.social.web.dto.PostResponse;
import org.springframework.stereotype.Component;

import java.util.*;

/**
 * Entities -> responses for a whole PAGE using a FIXED number of queries (never one per post):
 *   Q1 posts (done by the caller)   Q2 authors   Q3 post_skills   Q4 skill names (only if some post has skills)
 * Must be called inside a transaction (open-in-view is off).
 */
@Component
class PostAssembler {

    private final ProfileQueryService profiles;
    private final SkillCatalog skillCatalog;
    private final PostRepository posts;

    PostAssembler(ProfileQueryService profiles, SkillCatalog skillCatalog, PostRepository posts) {
        this.profiles = profiles; this.skillCatalog = skillCatalog; this.posts = posts;
    }

    List<PostResponse> assemble(List<Post> page, long viewerId) {
        if (page.isEmpty()) return List.of();

        Set<Long> authorIds = new HashSet<>();
        List<Long> postIds = new ArrayList<>();
        for (Post p : page) { authorIds.add(p.getAuthorId()); postIds.add(p.getId()); }

        Map<Long, ProfileSummary> authors = profiles.getSummaries(authorIds);               // Q2

        Map<Long, List<Long>> skillIdsByPost = new HashMap<>();
        Set<Long> allSkillIds = new HashSet<>();
        for (PostSkillRow r : posts.findSkillRows(postIds)) {                                // Q3
            skillIdsByPost.computeIfAbsent(r.getPostId(), k -> new ArrayList<>()).add(r.getSkillId());
            allSkillIds.add(r.getSkillId());
        }
        Map<Long, String> skillNames = skillCatalog.namesByIds(allSkillIds);                 // Q4 (skipped if empty)

        List<PostResponse> out = new ArrayList<>(page.size());
        for (Post p : page) {
            ProfileSummary a = authors.getOrDefault(p.getAuthorId(),
                    new ProfileSummary(p.getAuthorId(), "Deleted user", null, null));        // defensive fallback

            PostResponse.Collab collab = null;
            if (p.getCollabStatus() != null) {
                List<String> names = skillIdsByPost.getOrDefault(p.getId(), List.of()).stream()
                        .map(skillNames::get).filter(Objects::nonNull).sorted().toList();    // stable order
                collab = new PostResponse.Collab(p.getCollabStatus(), names);
            }
            out.add(new PostResponse(p.getId(),
                    new PostResponse.Author(a.id(), a.displayName(), a.avatarUrl(), a.department()),
                    p.getType(), p.getContent(), null /* imageUrl: storage branch */, collab,
                    new PostResponse.Viewer(p.getAuthorId().equals(viewerId)), p.getCreatedAt()));
        }
        return out;
    }
}