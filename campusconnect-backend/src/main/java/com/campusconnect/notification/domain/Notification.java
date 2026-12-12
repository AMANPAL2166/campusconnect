package com.campusconnect.notification.domain;

import jakarta.persistence.*;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.time.Instant;
import java.time.temporal.ChronoUnit;

@Entity
@Table(name = "notifications")
public class Notification {

    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "recipient_id", nullable = false, updatable = false)
    private Long recipientId;                  // plain ids: no Java link to other modules

    @Column(name = "actor_id", updatable = false)
    private Long actorId;

    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)            // VARCHAR + CHECK column, not a native ENUM
    @Column(nullable = false, length = 25, updatable = false)
    private NotificationType type;

    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(name = "entity_type", length = 15, updatable = false)
    private TargetType entityType;

    @Column(name = "entity_id", updatable = false)
    private Long entityId;

    @Column(name = "read_at")
    private Instant readAt;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt = Instant.now().truncatedTo(ChronoUnit.MICROS);

    protected Notification() {}

    public Notification(Long recipientId, Long actorId, NotificationType type, TargetType entityType, Long entityId) {
        this.recipientId = recipientId; this.actorId = actorId; this.type = type;
        this.entityType = entityType; this.entityId = entityId;
    }

    public Long getId() { return id; }
    public Long getRecipientId() { return recipientId; }
    public Long getActorId() { return actorId; }
    public NotificationType getType() { return type; }
    public TargetType getEntityType() { return entityType; }
    public Long getEntityId() { return entityId; }
    public Instant getReadAt() { return readAt; }
    public Instant getCreatedAt() { return createdAt; }

    @Override public boolean equals(Object o) { return this == o || (o instanceof Notification n && id != null && id.equals(n.id)); }
    @Override public int hashCode() { return getClass().hashCode(); }
}