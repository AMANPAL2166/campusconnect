package com.campusconnect.social.web;

import com.campusconnect.common.security.AuthenticatedUser;
import com.campusconnect.social.service.LikeService;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/posts/{id}/like")
public class LikeController {

    private final LikeService likes;

    public LikeController(LikeService likes) { this.likes = likes; }

    // 204, not the new count: React updates optimistically and the truth arrives on the next load (Phase F).
    @PutMapping
    public ResponseEntity<Void> like(@PathVariable long id, @AuthenticationPrincipal AuthenticatedUser me) {
        likes.like(me.id(), id);
        return ResponseEntity.noContent().build();
    }

    @DeleteMapping
    public ResponseEntity<Void> unlike(@PathVariable long id, @AuthenticationPrincipal AuthenticatedUser me) {
        likes.unlike(me.id(), id);
        return ResponseEntity.noContent().build();
    }
}