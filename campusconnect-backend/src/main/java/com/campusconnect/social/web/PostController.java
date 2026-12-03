package com.campusconnect.social.web;

import com.campusconnect.common.security.AuthenticatedUser;
import com.campusconnect.social.service.PostService;
import com.campusconnect.social.web.dto.*;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.net.URI;

@RestController
@RequestMapping("/api/v1/posts")
public class PostController {

    private final PostService postService;

    public PostController(PostService postService) { this.postService = postService; }

    @PostMapping   // POST: creates a new resource at a server-chosen URL -> 201 + Location
    public ResponseEntity<PostResponse> create(@Valid @RequestBody CreatePostRequest req,
                                               @AuthenticationPrincipal AuthenticatedUser me) {
        PostResponse created = postService.create(me, req);
        return ResponseEntity.created(URI.create("/api/v1/posts/" + created.id())).body(created);
    }

    @GetMapping("/{id}")
    public PostResponse get(@PathVariable long id, @AuthenticationPrincipal AuthenticatedUser me) {
        return postService.get(me.id(), id);
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<Void> delete(@PathVariable long id, @AuthenticationPrincipal AuthenticatedUser me) {
        postService.delete(me, id);
        return ResponseEntity.noContent().build();
    }

    @PutMapping("/{id}/collab-status")
    public PostResponse setCollabStatus(@PathVariable long id, @Valid @RequestBody SetCollabStatusRequest req,
                                        @AuthenticationPrincipal AuthenticatedUser me) {
        return postService.setCollabStatus(me, id, req.status());
    }
}