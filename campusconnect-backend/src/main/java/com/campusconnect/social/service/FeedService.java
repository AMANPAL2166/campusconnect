package com.campusconnect.social.service;

import com.campusconnect.common.exception.ApiException;
import com.campusconnect.common.pagination.CursorPage;
import com.campusconnect.common.pagination.Cursors;
import com.campusconnect.profile.api.ProfileQueryService;
import com.campusconnect.social.domain.Post;
import com.campusconnect.social.repository.FollowRepository;
import com.campusconnect.social.repository.PostRepository;
import com.campusconnect.social.web.dto.PostResponse;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

@Service
public class FeedService {

    private final PostRepository posts;
    private final FollowRepository follows;
    private final PostAssembler assembler;
    private final ProfileQueryService profiles;

    FeedService(PostRepository posts, FollowRepository follows, PostAssembler assembler, ProfileQueryService profiles) {
        this.posts = posts; this.follows = follows; this.assembler = assembler; this.profiles = profiles;
    }

    @Transactional(readOnly = true)
    public CursorPage<PostResponse> campus(long viewerId, String cursor, int limit) {
        int n = Cursors.checkLimit(limit);
        long before = Cursors.decode(cursor);
        return page(posts.findByIdLessThanOrderByIdDesc(before, PageRequest.of(0, n + 1)), n, viewerId);
    }

    /**
     * Fan-out-on-read (Phase G, G1). Q1: ids I follow (covering). Q2: their newest posts.
     * Two simple queries instead of one OR + subquery: no precedence trap, and the plan is predictable.
     */
    @Transactional(readOnly = true)
    public CursorPage<PostResponse> following(long viewerId, String cursor, int limit) {
        int n = Cursors.checkLimit(limit);
        long before = Cursors.decode(cursor);
        List<Long> authors = new ArrayList<>(follows.findFolloweeIds(viewerId));
        authors.add(viewerId);                                       // own posts included (Phase G decision)
        return page(posts.findByAuthorIdInAndIdLessThanOrderByIdDesc(authors, before, PageRequest.of(0, n + 1)),
                n, viewerId);
    }

    @Transactional(readOnly = true)
    public CursorPage<PostResponse> byAuthor(long viewerId, long authorId, String cursor, int limit) {
        int n = Cursors.checkLimit(limit);
        long before = Cursors.decode(cursor);
        if (profiles.getSummaries(Set.of(authorId)).isEmpty()) {
            throw ApiException.notFound("RESOURCE_NOT_FOUND", "User not found");
        }
        return page(posts.findByAuthorIdAndIdLessThanOrderByIdDesc(authorId, before, PageRequest.of(0, n + 1)), n, viewerId);
    }

    private CursorPage<PostResponse> page(List<Post> rows, int n, long viewerId) {
        boolean hasMore = rows.size() > n;
        List<Post> pageRows = hasMore ? rows.subList(0, n) : rows;
        String next = hasMore ? Cursors.encode(pageRows.get(n - 1).getId()) : null;
        return new CursorPage<>(assembler.assemble(pageRows, viewerId), next);
    }
}