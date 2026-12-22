package com.campusconnect.profile.api;

import java.util.List;

/**
 * fulltext: a boolean-mode string built by the search module's SearchQuerySanitizer, or null for "no keyword".
 * skillIds: ids that must ALL be present (AND). Empty = no skill filter.
 */
public record PeopleSearchCriteria(String fulltext, List<Long> skillIds, String department, Integer year) {}