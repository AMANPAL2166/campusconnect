package com.campusconnect.social.api;

import java.util.List;

/** fulltext comes from the search module's sanitizer (or null). type: a PostType name or null. */
public record PostSearchCriteria(String fulltext, List<Long> skillIds, String type, boolean collabOpen) {}