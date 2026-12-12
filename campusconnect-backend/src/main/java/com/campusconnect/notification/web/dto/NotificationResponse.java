package com.campusconnect.notification.web.dto;

import com.campusconnect.notification.domain.NotificationType;
import com.campusconnect.notification.domain.TargetType;

import java.time.Instant;

/** Structured data, not display text: React renders the sentence, wording changes need no migration (Phase F). */
public record NotificationResponse(long id, NotificationType type, Actor actor, Target target,
                                   boolean read, Instant createdAt) {

    /** null for system notices. */
    public record Actor(long id, String displayName, String avatarUrl) {}

    /** null when there is no target. A deleted target is NOT an error: React shows "no longer available". */
    public record Target(TargetType type, long id) {}
}