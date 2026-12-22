package com.campusconnect.profile.api;

import com.campusconnect.common.pagination.CursorPage;

public interface PeopleSearchService {
    /** Keyword mode (fulltext != null): top-50 by relevance, offset cursor. Otherwise: newest users first, id cursor. */
    CursorPage<PersonHit> search(PeopleSearchCriteria criteria, String cursor, int limit);
}