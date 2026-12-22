package com.campusconnect.search.service;

import com.campusconnect.common.exception.ApiException;
import com.campusconnect.common.pagination.CursorPage;
import com.campusconnect.common.pagination.Cursors;
import com.campusconnect.common.ratelimit.FixedWindowLimiter;
import com.campusconnect.profile.api.*;
import com.campusconnect.social.api.PostResponse;
import com.campusconnect.social.api.PostSearchCriteria;
import com.campusconnect.social.api.PostSearchService;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * Orchestration only (Phase D): validate -> sanitize -> resolve skill names -> delegate to the module that owns the data.
 * NOT @Transactional: each delegate opens its own short read-only transaction.
 */
@Service
public class SearchService {

    private static final int MAX_SKILLS = 5, MIN_Q = 2, MAX_Q = 100, MAX_DEPARTMENT = 100;

    private final SearchQuerySanitizer sanitizer;
    private final SkillCatalog skillCatalog;
    private final PeopleSearchService peopleSearch;
    private final PostSearchService postSearch;
    private final FixedWindowLimiter limiter;

    SearchService(SearchQuerySanitizer sanitizer, SkillCatalog skillCatalog, PeopleSearchService peopleSearch,
                  PostSearchService postSearch, @Value("${app.search.max-per-minute:60}") int maxPerMinute) {
        this.sanitizer = sanitizer; this.skillCatalog = skillCatalog;
        this.peopleSearch = peopleSearch; this.postSearch = postSearch;
        this.limiter = new FixedWindowLimiter(maxPerMinute, Duration.ofMinutes(1), 50_000);
    }

    public CursorPage<PersonHit> people(long me, String q, String skills, String department, Integer year,
                                        String cursor, int limit) {
        limiter.acquireOrThrow(String.valueOf(me));
        int n = Cursors.checkLimit(limit);
        String fulltext = keyword(q);
        List<String> skillNames = skillNames(skills);
        String dept = blankToNull(department);
        if (dept != null && dept.length() > MAX_DEPARTMENT) throw bad("department is too long");
        if (year != null && (year < 1 || year > 8)) throw bad("year must be between 1 and 8");
        if (fulltext == null && skillNames.isEmpty() && dept == null && year == null) {
            throw needsFilter("q, skills, department or year");
        }
        Optional<List<Long>> skillIds = resolve(skillNames);
        if (skillIds.isEmpty()) return new CursorPage<>(List.of(), null);   // an unknown skill: nobody has ALL of them
        return peopleSearch.search(new PeopleSearchCriteria(fulltext, skillIds.get(), dept, year), cursor, n);
    }

    public CursorPage<PostResponse> posts(long me, String q, String skills, String type, Boolean collabOpen,
                                          String cursor, int limit) {
        limiter.acquireOrThrow(String.valueOf(me));
        int n = Cursors.checkLimit(limit);
        String fulltext = keyword(q);
        List<String> skillNames = skillNames(skills);
        if (Boolean.FALSE.equals(collabOpen)) throw bad("collabOpen can only be true (leave it out to turn the filter off)");
        boolean collab = Boolean.TRUE.equals(collabOpen);
        // `type` alone is NOT enough: it has no index (Phase E, E3), so it may only narrow an indexed search.
        if (fulltext == null && skillNames.isEmpty() && !collab) throw needsFilter("q, skills or collabOpen=true");
        Optional<List<Long>> skillIds = resolve(skillNames);
        if (skillIds.isEmpty()) return new CursorPage<>(List.of(), null);
        return postSearch.search(me, new PostSearchCriteria(fulltext, skillIds.get(), blankToNull(type), collab), cursor, n);
    }

    // ---- helpers ----
    private String keyword(String q) {
        if (q == null || q.isBlank()) return null;
        String t = q.trim();
        if (t.length() < MIN_Q || t.length() > MAX_Q) throw bad("q must be between " + MIN_Q + " and " + MAX_Q + " characters");
        return sanitizer.toBooleanQuery(t).orElseThrow(() ->
                ApiException.badRequest("INVALID_QUERY", "Use longer or more specific search words"));
    }

    private static List<String> skillNames(String raw) {
        List<String> out = new ArrayList<>();
        if (raw == null || raw.isBlank()) return out;
        for (String s : raw.split(",")) if (!s.isBlank()) out.add(s.trim());
        if (out.size() > MAX_SKILLS) throw bad("At most " + MAX_SKILLS + " skills");
        return out;
    }

    private Optional<List<Long>> resolve(List<String> skillNames) {
        return skillNames.isEmpty() ? Optional.of(List.of()) : skillCatalog.idsIfAllExist(skillNames);
    }

    private static String blankToNull(String s) { return (s == null || s.isBlank()) ? null : s.trim(); }
    private static ApiException bad(String msg) { return ApiException.badRequest("VALIDATION_FAILED", msg); }
    private static ApiException needsFilter(String hint) {
        return ApiException.badRequest("SEARCH_NEEDS_FILTER", "Add at least one filter: " + hint);
    }
}