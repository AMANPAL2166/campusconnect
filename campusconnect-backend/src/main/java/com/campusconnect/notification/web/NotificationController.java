package com.campusconnect.notification.web;

import com.campusconnect.common.pagination.CursorPage;
import com.campusconnect.common.security.AuthenticatedUser;
import com.campusconnect.notification.service.NotificationService;
import com.campusconnect.notification.web.dto.NotificationResponse;
import com.campusconnect.notification.web.dto.UnreadCountResponse;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/notifications")
public class NotificationController {

    private final NotificationService service;

    public NotificationController(NotificationService service) { this.service = service; }

    // The tiny poll. no-store: a cached count would defeat the point.
    @GetMapping("/unread-count")
    public ResponseEntity<UnreadCountResponse> unreadCount(@AuthenticationPrincipal AuthenticatedUser me) {
        return ResponseEntity.ok().header("Cache-Control", "no-store")
                .body(new UnreadCountResponse(service.unreadCount(me.id())));
    }

    @GetMapping
    public ResponseEntity<CursorPage<NotificationResponse>> list(@RequestParam(required = false) String cursor,
                                                                 @RequestParam(defaultValue = "20") int limit,
                                                                 @AuthenticationPrincipal AuthenticatedUser me) {
        return ResponseEntity.ok().header("Cache-Control", "private, no-cache").body(service.list(me.id(), cursor, limit));
    }

    // POST on an action, not PATCH {read:true}: we do not expose a general update on read_at (Phase F).
    @PostMapping("/{id}/read")
    public ResponseEntity<Void> markRead(@PathVariable long id, @AuthenticationPrincipal AuthenticatedUser me) {
        service.markRead(me.id(), id);
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/read-all")
    public ResponseEntity<Void> markAllRead(@AuthenticationPrincipal AuthenticatedUser me) {
        service.markAllRead(me.id());
        return ResponseEntity.noContent().build();
    }
}