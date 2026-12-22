
package com.campusconnect.social.service;

import com.campusconnect.common.pagination.CursorPage;
import com.campusconnect.common.pagination.Cursors;
import com.campusconnect.common.pagination.RankedPaging;
import com.campusconnect.social.api.PostSearchCriteria;
import com.campusconnect.social.api.PostSearchService;
import com.campusconnect.social.domain.Post;
import com.campusconnect.social.repository.PostSearchRepository;
import com.campusconnect.social.repository.PostRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

@Service
class PostSearchServiceImpl implements PostSearchService {

    private final PostSearchRepository search;
    private final PostRepository posts;
    private final PostAssembler assembler;

    PostSearchServiceImpl(
            PostSearchRepository search,
            PostRepository posts,
            PostAssembler assembler
    ) {
        this.search = search;
        this.posts = posts;
        this.assembler = assembler;
    }

    @Override
    @Transactional(readOnly = true)
    public CursorPage<com.campusconnect.social.api.PostResponse> search(
            long viewerId,
            PostSearchCriteria criteria,
            String cursor,
            int limit
    ) {
        Cursors.checkLimit(limit);

        CursorPage<Long> ids;

        if (criteria.fulltext() != null) {
            // Keyword mode: relevance-ranked, maximum 50 results.
            RankedPaging.Window window = RankedPaging.window(cursor, limit);

            ids = RankedPaging.page(
                    search.ranked(
                            criteria,
                            criteria.type(),
                            window.offset(),
                            window.fetchSize()
                    ),
                    window
            );

        } else {
            // Filter-only mode: newest posts first using ID cursor.
            long before = Cursors.decode(cursor);

            List<Long> fetched = search.byFilters(
                    criteria,
                    criteria.type(),
                    before,
                    limit + 1
            );

            boolean hasMore = fetched.size() > limit;

            List<Long> page = hasMore
                    ? fetched.subList(0, limit)
                    : fetched;

            ids = new CursorPage<>(
                    page,
                    hasMore
                            ? Cursors.encode(page.get(limit - 1))
                            : null
            );
        }

        // Fetch actual Post entities.
        List<Long> postIds = ids.items();

        if (postIds.isEmpty()) {
            return new CursorPage<>(List.of(), ids.nextCursor());
        }

        // findAllById does not guarantee search order.
        Map<Long, Post> postsById = new HashMap<>();

        for (Post post : posts.findAllById(postIds)) {
            postsById.put(post.getId(), post);
        }

        // Restore the original search ranking/order.
        List<Post> orderedPosts = new ArrayList<>(postIds.size());

        for (Long id : postIds) {
            Post post = postsById.get(id);
            if (post != null) {
                orderedPosts.add(post);
            }
        }

        // Existing assembler returns the web DTO.
        List<com.campusconnect.social.web.dto.PostResponse> assembled =
                assembler.assemble(orderedPosts, viewerId);

        // Convert web DTO to the public social API DTO.
        List<com.campusconnect.social.api.PostResponse> result =
                assembled.stream()
                        .map(PostSearchServiceImpl::toApiResponse)
                        .toList();

        return new CursorPage<>(result, ids.nextCursor());
    }

    private static com.campusconnect.social.api.PostResponse toApiResponse(
            com.campusconnect.social.web.dto.PostResponse source
    ) {
        com.campusconnect.social.api.PostResponse.Author author =
                new com.campusconnect.social.api.PostResponse.Author(
                        source.author().id(),
                        source.author().displayName(),
                        source.author().avatarUrl(),
                        source.author().department()
                );

        com.campusconnect.social.api.PostResponse.Collab collab = null;

        if (source.collab() != null) {
            collab = new com.campusconnect.social.api.PostResponse.Collab(
                    source.collab().status(),
                    source.collab().requiredSkills()
            );
        }

        return new com.campusconnect.social.api.PostResponse(
                source.id(),
                author,
                source.type(),
                source.content(),
                source.imageUrl(),
                collab,
                new com.campusconnect.social.api.PostResponse.Stats(
                        source.stats().likeCount(),
                        source.stats().commentCount()
                ),
                new com.campusconnect.social.api.PostResponse.Viewer(
                        source.viewer().author(),
                        source.viewer().liked(),
                        source.viewer().collabRequestStatus()
                ),
                source.createdAt()
        );
    }
}
