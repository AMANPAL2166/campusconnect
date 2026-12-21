package com.campusconnect.social.web;

import com.campusconnect.common.security.AuthenticatedUser;
import com.campusconnect.social.service.PostService;
import com.campusconnect.social.web.dto.*;
import jakarta.validation.Valid;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.net.URI;

@RestController
@RequestMapping("/api/v1/posts")
public class PostController {

    private final PostService postService;

    public PostController(PostService postService) {
        this.postService = postService;
    }

    @PostMapping(consumes = MediaType.APPLICATION_JSON_VALUE)          // text-only post (unchanged for existing clients)
    public ResponseEntity<PostResponse> create(@Valid @RequestBody CreatePostRequest req,
                                               @AuthenticationPrincipal AuthenticatedUser me) {
        return created(postService.create(me, req, null));
    }

    // Two parts: "data" (JSON, MUST be sent with Content-Type application/json) and an optional "image" file.
    @PostMapping(consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<PostResponse> createWithImage(@Valid @RequestPart("data") CreatePostRequest data,
                                                        @RequestPart(value = "image", required = false) MultipartFile image,
                                                        @AuthenticationPrincipal AuthenticatedUser me) {
        return created(postService.create(me, data, image));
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

    private static ResponseEntity<PostResponse> created(PostResponse p) {
        return ResponseEntity.created(URI.create("/api/v1/posts/" + p.id())).body(p);
    }
}