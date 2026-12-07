package com.campusconnect.social.web;

import com.campusconnect.common.pagination.CursorPage;
import com.campusconnect.common.security.AuthenticatedUser;
import com.campusconnect.social.service.FeedService;
import com.campusconnect.social.web.dto.PostResponse;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1")
public class FeedController {

    private final FeedService feed;

    public FeedController(FeedService feed) { this.feed = feed; }

    @GetMapping("/feed/campus")
    public CursorPage<PostResponse> campus(@RequestParam(required = false) String cursor,
                                           @RequestParam(defaultValue = "20") int limit,
                                           @AuthenticationPrincipal AuthenticatedUser me) {
        return feed.campus(me.id(), cursor, limit);
    }

    @GetMapping("/users/{id}/posts")
    public CursorPage<PostResponse> userPosts(@PathVariable long id,
                                              @RequestParam(required = false) String cursor,
                                              @RequestParam(defaultValue = "20") int limit,
                                              @AuthenticationPrincipal AuthenticatedUser me) {
        return feed.byAuthor(me.id(), id, cursor, limit);
    }
    @GetMapping("/feed/following")
    public CursorPage<PostResponse> following(@RequestParam(required = false) String cursor,
                                              @RequestParam(defaultValue = "20") int limit,
                                              @AuthenticationPrincipal AuthenticatedUser me) {
        return feed.following(me.id(), cursor, limit);
    }
}