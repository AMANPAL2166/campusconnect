package com.campusconnect.social.service;

import com.campusconnect.profile.api.ProfileQueryService;
import com.campusconnect.profile.api.ProfileSummary;
import com.campusconnect.profile.api.SkillCatalog;
import com.campusconnect.social.api.CollabRequestStatusLookup;
import com.campusconnect.social.domain.Post;
import com.campusconnect.social.repository.*;
import com.campusconnect.social.web.dto.PostResponse;
import org.springframework.stereotype.Component;

import java.util.*;

/**
 * Entities -> responses for a whole PAGE with a FIXED number of queries (never one per post):
 *   Q1 posts (caller)  Q2 authors  Q3 post_skills  Q4 skill names (only if any)
 *   Q5 like counts     Q6 comment counts           Q7 "did I like these?"
 * Must be called inside a transaction (open-in-view is off).
 */
@Component
class PostAssembler {

    private final ProfileQueryService profiles;
    private final SkillCatalog skillCatalog;
    private final PostRepository posts;
    private final PostLikeRepository likes;
    private final CommentRepository comments;
    private final CollabRequestStatusLookup collabRequestStatusLookup;

    PostAssembler(ProfileQueryService profiles,
                  SkillCatalog skillCatalog,
                  PostRepository posts,
                  PostLikeRepository likes,
                  CommentRepository comments,
                  CollabRequestStatusLookup collabRequestStatusLookup) {
        this.profiles = profiles;
        this.skillCatalog = skillCatalog;
        this.posts = posts;
        this.likes = likes;
        this.comments = comments;
        this.collabRequestStatusLookup = collabRequestStatusLookup;
    }

    List<PostResponse> assemble(List<Post> page, long viewerId) {
        if (page.isEmpty()) return List.of();

        Set<Long> authorIds = new HashSet<>();
        List<Long> postIds = new ArrayList<>();
        for (Post p : page) {
            authorIds.add(p.getAuthorId());
            postIds.add(p.getId());
        }

        Map<Long, ProfileSummary> authors = profiles.getSummaries(authorIds);                      // Q2

        Map<Long, List<Long>> skillIdsByPost = new HashMap<>();
        Set<Long> allSkillIds = new HashSet<>();
        for (PostSkillRow r : posts.findSkillRows(postIds)) {                                       // Q3
            skillIdsByPost.computeIfAbsent(r.getPostId(), k -> new ArrayList<>()).add(r.getSkillId());
            allSkillIds.add(r.getSkillId());
        }
        Map<Long, String> skillNames = skillCatalog.namesByIds(allSkillIds);                        // Q4

        Map<Long, Long> likeCounts = toMap(likes.countByPosts(postIds));                            // Q5
        Map<Long, Long> commentCounts = toMap(comments.countByPosts(postIds));                      // Q6
        Set<Long> likedByMe = new HashSet<>(likes.findLikedAmong(viewerId, postIds));               // Q7

        // Batch lookup for viewer's collab request status across postIds (replace method name if different)
        // Batch lookup for viewer's collab request status across postIds
        Map<Long, String> collabRequestStatuses =
                collabRequestStatusLookup.statusesForViewer(viewerId, postIds);

        List<PostResponse> out = new ArrayList<>(page.size());
        for (Post p : page) {
            ProfileSummary a = authors.getOrDefault(p.getAuthorId(),
                    new ProfileSummary(p.getAuthorId(), "Deleted user", null, null));

            PostResponse.Collab collab = null;
            if (p.getCollabStatus() != null) {
                List<String> names = skillIdsByPost.getOrDefault(p.getId(), List.of()).stream()
                        .map(skillNames::get)
                        .filter(Objects::nonNull)
                        .sorted()
                        .toList();
                collab = new PostResponse.Collab(p.getCollabStatus(), names);
            }

            String collabStatusForViewer = collabRequestStatuses.get(p.getId()); // ya "NONE" agar default string chahiye

            out.add(new PostResponse(
                    p.getId(),
                    new PostResponse.Author(a.id(), a.displayName(), a.avatarUrl(), a.department()),
                    p.getType(),
                    p.getContent(),
                    null, // imageUrl: storage branch
                    collab,
                    new PostResponse.Stats(
                            likeCounts.getOrDefault(p.getId(), 0L),
                            commentCounts.getOrDefault(p.getId(), 0L)
                    ),
                    new PostResponse.Viewer(
                            p.getAuthorId().equals(viewerId),
                            likedByMe.contains(p.getId()),
                            collabStatusForViewer
                    ),
                    p.getCreatedAt()
            ));
        }
        return out;
    }

    private static Map<Long, Long> toMap(List<CountRow> rows) {
        Map<Long, Long> m = new HashMap<>();
        for (CountRow r : rows) {
            m.put(r.getPostId(), r.getCnt());
        }
        return m;
    }
}