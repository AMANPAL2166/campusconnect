package com.campusconnect.profile.api;

import java.util.Collection;
import java.util.Map;
import java.util.List;
import java.util.Optional;
public interface SkillCatalog {

    /** Normalizes names, creates missing skills, returns normalizedName -> id. Must run inside the caller's transaction. */
    Map<String, Long> resolveOrCreate(Collection<String> rawNames);

    /** One query: skill ids -> names (for rendering). */
    Map<Long, String> namesByIds(Collection<Long> skillIds);
    /**
     * READ-ONLY (never creates skills, unlike resolveOrCreate). Normalizes names (400 INVALID_SKILL for junk).
     * Optional.empty() means at least one skill is not in the vocabulary, so nobody can have ALL of them.
     */
    Optional<List<Long>> idsIfAllExist(Collection<String> rawNames);
}