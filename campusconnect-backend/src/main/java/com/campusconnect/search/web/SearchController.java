package com.campusconnect.search.web;

import com.campusconnect.common.pagination.CursorPage;
import com.campusconnect.common.security.AuthenticatedUser;
import com.campusconnect.profile.api.PersonHit;
import com.campusconnect.search.service.SearchService;
import com.campusconnect.social.api.PostResponse;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/search")
public class SearchController {

    private final SearchService search;

    public SearchController(SearchService search) { this.search = search; }

    // GET: safe, read-only, parameters in the URL so results can be bookmarked and retried (Phase F).
    // NOTE for React: encodeURIComponent("c++") = "c%2B%2B". A raw "+" in a query string means SPACE.
    @GetMapping("/people")
    public ResponseEntity<CursorPage<PersonHit>> people(@RequestParam(required = false) String q,
                                                        @RequestParam(required = false) String skills,
                                                        @RequestParam(required = false) String department,
                                                        @RequestParam(required = false) Integer year,
                                                        @RequestParam(required = false) String cursor,
                                                        @RequestParam(defaultValue = "20") int limit,
                                                        @AuthenticationPrincipal AuthenticatedUser me) {
        return ResponseEntity.ok().header("Cache-Control", "private, no-cache")
                .body(search.people(me.id(), q, skills, department, year, cursor, limit));
    }

    @GetMapping("/posts")
    public ResponseEntity<CursorPage<PostResponse>> posts(@RequestParam(required = false) String q,
                                                          @RequestParam(required = false) String skills,
                                                          @RequestParam(required = false) String type,
                                                          @RequestParam(required = false) Boolean collabOpen,
                                                          @RequestParam(required = false) String cursor,
                                                          @RequestParam(defaultValue = "20") int limit,
                                                          @AuthenticationPrincipal AuthenticatedUser me) {
        return ResponseEntity.ok().header("Cache-Control", "private, no-cache")
                .body(search.posts(me.id(), q, skills, type, collabOpen, cursor, limit));
    }
}