package com.campusconnect.social.web;

import com.campusconnect.common.pagination.CursorPage;
import com.campusconnect.common.security.AuthenticatedUser;
import com.campusconnect.social.service.CommentService;
import com.campusconnect.social.web.dto.CommentResponse;
import com.campusconnect.social.web.dto.CreateCommentRequest;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1")
public class CommentController {

    private final CommentService comments;

    public CommentController(CommentService comments) { this.comments = comments; }

    @PostMapping("/posts/{id}/comments")
    public ResponseEntity<CommentResponse> create(@PathVariable long id, @Valid @RequestBody CreateCommentRequest req,
                                                  @AuthenticationPrincipal AuthenticatedUser me) {
        return ResponseEntity.status(HttpStatus.CREATED).body(comments.create(me, id, req.content()));
    }

    @GetMapping("/posts/{id}/comments")
    public CursorPage<CommentResponse> list(@PathVariable long id, @RequestParam(required = false) String cursor,
                                            @RequestParam(defaultValue = "20") int limit,
                                            @AuthenticationPrincipal AuthenticatedUser me) {
        return comments.list(me, id, cursor, limit);
    }

    // Shallow URL: comment ids are globally unique, so no "does it belong to this post?" check to get wrong (Phase F).
    @DeleteMapping("/comments/{id}")
    public ResponseEntity<Void> delete(@PathVariable long id, @AuthenticationPrincipal AuthenticatedUser me) {
        comments.delete(me, id);
        return ResponseEntity.noContent().build();
    }
}