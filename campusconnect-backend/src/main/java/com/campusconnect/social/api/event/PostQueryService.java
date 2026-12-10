package com.campusconnect.social.api;

import java.util.Collection;
import java.util.Map;
import java.util.Optional;

public interface PostQueryService {
    /** Soft-deleted posts are "not found". */
    Optional<PostBrief> find(long postId);

    /** ONE query. Missing / deleted posts are simply absent from the map. */
    Map<Long, PostBrief> findAll(Collection<Long> postIds);
}