package com.campusconnect.social.api;

import com.campusconnect.common.pagination.CursorPage;

public interface PostSearchService {
    /** Keyword mode: top-50 by relevance (offset cursor). Otherwise newest first (id cursor). Deleted posts never appear. */
    CursorPage<PostResponse> search(long viewerId, PostSearchCriteria criteria, String cursor, int limit);
}