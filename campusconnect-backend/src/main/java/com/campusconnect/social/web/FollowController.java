package com.campusconnect.social.web;

import com.campusconnect.common.pagination.CursorPage;
import com.campusconnect.common.security.AuthenticatedUser;
import com.campusconnect.social.service.FollowService;
import com.campusconnect.social.web.dto.SocialStatsResponse;
import com.campusconnect.social.web.dto.UserListItem;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/users/{id}")
public class FollowController {

    private final FollowService follows;

    public FollowController(FollowService follows) { this.follows = follows; }

    // PUT = "make this state true". HTTP defines it as idempotent, so retries and double clicks are safe (F1).
    @PutMapping("/follow")
    public ResponseEntity<Void> follow(@PathVariable long id, @AuthenticationPrincipal AuthenticatedUser me) {
        follows.follow(me.id(), id);
        return ResponseEntity.noContent().build();
    }

    @DeleteMapping("/follow")
    public ResponseEntity<Void> unfollow(@PathVariable long id, @AuthenticationPrincipal AuthenticatedUser me) {
        follows.unfollow(me.id(), id);
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/followers")
    public CursorPage<UserListItem> followers(@PathVariable long id, @RequestParam(required = false) String cursor,
                                              @RequestParam(defaultValue = "20") int limit,
                                              @AuthenticationPrincipal AuthenticatedUser me) {
        return follows.followers(me.id(), id, cursor, limit);
    }

    @GetMapping("/following")
    public CursorPage<UserListItem> following(@PathVariable long id, @RequestParam(required = false) String cursor,
                                              @RequestParam(defaultValue = "20") int limit,
                                              @AuthenticationPrincipal AuthenticatedUser me) {
        return follows.following(me.id(), id, cursor, limit);
    }

    @GetMapping("/social-stats")
    public SocialStatsResponse stats(@PathVariable long id, @AuthenticationPrincipal AuthenticatedUser me) {
        return follows.stats(me.id(), id);
    }
}