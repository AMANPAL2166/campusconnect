package com.campusconnect.social.service;

import com.campusconnect.social.api.PostBrief;
import com.campusconnect.social.api.PostQueryService;
import com.campusconnect.social.domain.Post;
import com.campusconnect.social.repository.PostRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.*;

@Service
class PostQueryServiceImpl implements PostQueryService {

    private static final int PREVIEW_CHARS = 140;
    private final PostRepository posts;

    PostQueryServiceImpl(PostRepository posts) { this.posts = posts; }

    @Override
    @Transactional(readOnly = true)
    public Optional<PostBrief> find(long postId) {
        return posts.findById(postId).map(PostQueryServiceImpl::brief);   // @SQLRestriction hides deleted posts
    }

    @Override
    @Transactional(readOnly = true)
    public Map<Long, PostBrief> findAll(Collection<Long> postIds) {
        if (postIds.isEmpty()) return Map.of();
        Map<Long, PostBrief> out = new HashMap<>();
        for (Post p : posts.findAllById(new HashSet<>(postIds))) out.put(p.getId(), brief(p));
        return out;
    }

    private static PostBrief brief(Post p) {
        String c = p.getContent();
        return new PostBrief(p.getId(), p.getAuthorId(), c.length() <= PREVIEW_CHARS ? c : c.substring(0, PREVIEW_CHARS),
                p.getCollabStatus() == null ? null : p.getCollabStatus().name());
    }
}