package com.campusconnect.social.service;

import com.campusconnect.common.exception.ApiException;
import com.campusconnect.common.pagination.CursorPage;
import com.campusconnect.common.pagination.Cursors;
import com.campusconnect.profile.api.ProfileQueryService;
import com.campusconnect.social.domain.Post;
import com.campusconnect.social.repository.PostRepository;
import com.campusconnect.social.web.dto.PostResponse;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Set;

@Service
public class FeedService {

    private final PostRepository posts;
    private final PostAssembler assembler;
    private final ProfileQueryService profiles;

    FeedService(PostRepository posts, PostAssembler assembler, ProfileQueryService profiles) {
        this.posts = posts; this.assembler = assembler; this.profiles = profiles;
    }

    @Transactional(readOnly = true)
    public CursorPage<PostResponse> campus(long viewerId, String cursor, int limit) {
        int n = Cursors.checkLimit(limit);
        long before = Cursors.decode(cursor);
        List<Post> rows = posts.findByIdLessThanOrderByIdDesc(before, PageRequest.of(0, n + 1));   // ask for limit + 1
        return page(rows, n, viewerId);
    }

    @Transactional(readOnly = true)
    public CursorPage<PostResponse> byAuthor(long viewerId, long authorId, String cursor, int limit) {
        int n = Cursors.checkLimit(limit);
        long before = Cursors.decode(cursor);
        if (profiles.getSummaries(Set.of(authorId)).isEmpty()) {
            throw ApiException.notFound("RESOURCE_NOT_FOUND", "User not found");
        }
        List<Post> rows = posts.findByAuthorIdAndIdLessThanOrderByIdDesc(authorId, before, PageRequest.of(0, n + 1));
        return page(rows, n, viewerId);
    }

    /** The extra (limit+1)th row only answers "is there a next page?". It is never returned. */
    private CursorPage<PostResponse> page(List<Post> rows, int n, long viewerId) {
        boolean hasMore = rows.size() > n;
        List<Post> pageRows = hasMore ? rows.subList(0, n) : rows;
        String next = hasMore ? Cursors.encode(pageRows.get(n - 1).getId()) : null;
        return new CursorPage<>(assembler.assemble(pageRows, viewerId), next);
    }
}