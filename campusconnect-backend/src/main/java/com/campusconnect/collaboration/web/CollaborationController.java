package com.campusconnect.collaboration.web;

import com.campusconnect.collaboration.domain.RequestStatus;
import com.campusconnect.collaboration.service.CollaborationService;
import com.campusconnect.collaboration.web.dto.*;
import com.campusconnect.common.pagination.CursorPage;
import com.campusconnect.common.security.AuthenticatedUser;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1")
public class CollaborationController {

    private final CollaborationService service;

    public CollaborationController(CollaborationService service) { this.service = service; }

    // POST (not PUT): each success is a NEW row. A repeat is a visible conflict (409), not a silent success (F4).
    @PostMapping("/posts/{postId}/collab-requests")
    public ResponseEntity<CollabRequestResponse> create(@PathVariable long postId,
                                                        @Valid @RequestBody(required = false) CreateCollabRequest body,
                                                        @AuthenticationPrincipal AuthenticatedUser me) {
        String message = body == null ? null : body.message();
        return ResponseEntity.status(HttpStatus.CREATED).body(service.create(me.id(), postId, message));
    }

    @GetMapping("/posts/{postId}/collab-requests")
    public CursorPage<InboxItem> inbox(@PathVariable long postId,
                                       @RequestParam(required = false) RequestStatus status,
                                       @RequestParam(required = false) String cursor,
                                       @RequestParam(defaultValue = "20") int limit,
                                       @AuthenticationPrincipal AuthenticatedUser me) {
        return service.inbox(me.id(), postId, status, cursor, limit);
    }

    @GetMapping("/users/me/collab-requests")
    public CursorPage<MyRequestItem> mine(@RequestParam(required = false) RequestStatus status,
                                          @RequestParam(required = false) String cursor,
                                          @RequestParam(defaultValue = "20") int limit,
                                          @AuthenticationPrincipal AuthenticatedUser me) {
        return service.mine(me.id(), status, cursor, limit);
    }

    // Separate endpoints per transition (F4): different actor + rules + side effects for each.
    @PostMapping("/collab-requests/{id}/accept")
    public CollabRequestResponse accept(@PathVariable long id, @AuthenticationPrincipal AuthenticatedUser me) {
        return service.accept(me.id(), id);
    }

    @PostMapping("/collab-requests/{id}/reject")
    public CollabRequestResponse reject(@PathVariable long id, @AuthenticationPrincipal AuthenticatedUser me) {
        return service.reject(me.id(), id);
    }

    @PostMapping("/collab-requests/{id}/cancel")
    public CollabRequestResponse cancel(@PathVariable long id, @AuthenticationPrincipal AuthenticatedUser me) {
        return service.cancel(me.id(), id);
    }
}