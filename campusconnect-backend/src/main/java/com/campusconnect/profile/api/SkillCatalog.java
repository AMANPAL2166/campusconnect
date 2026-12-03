package com.campusconnect.profile.api;

import java.util.Collection;
import java.util.Map;

public interface SkillCatalog {

    /** Normalizes names, creates missing skills, returns normalizedName -> id. Must run inside the caller's transaction. */
    Map<String, Long> resolveOrCreate(Collection<String> rawNames);

    /** One query: skill ids -> names (for rendering). */
    Map<Long, String> namesByIds(Collection<Long> skillIds);
}