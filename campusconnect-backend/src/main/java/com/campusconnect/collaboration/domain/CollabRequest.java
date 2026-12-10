package com.campusconnect.collaboration.domain;

import jakarta.persistence.*;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.time.Instant;
import java.time.temporal.ChronoUnit;

/**
 * Status changes happen ONLY through the repository's conditional UPDATE (compare-and-set), never by
 * entity.setStatus(): a read-then-save is a lost-update race (Phase E). So there is no setter.
 * The generated column active_flag is deliberately NOT mapped: the database owns it.
 */
@Entity
@Table(name = "collaboration_requests")
public class CollabRequest {

    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "post_id", nullable = false, updatable = false)
    private Long postId;                      // plain ids: no Java link to social/auth

    @Column(name = "requester_id", nullable = false, updatable = false)
    private Long requesterId;

    @Column(length = 500)
    private String message;

    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)           // VARCHAR + CHECK column, not a native ENUM
    @Column(nullable = false, length = 10)
    private RequestStatus status = RequestStatus.PENDING;

    @Column(name = "decided_at")
    private Instant decidedAt;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt = Instant.now().truncatedTo(ChronoUnit.MICROS);

    protected CollabRequest() {}

    public CollabRequest(Long postId, Long requesterId, String message) {
        this.postId = postId;
        this.requesterId = requesterId;
        this.message = message;
    }

    public Long getId() { return id; }
    public Long getPostId() { return postId; }
    public Long getRequesterId() { return requesterId; }
    public String getMessage() { return message; }
    public RequestStatus getStatus() { return status; }
    public Instant getDecidedAt() { return decidedAt; }
    public Instant getCreatedAt() { return createdAt; }

    @Override public boolean equals(Object o) { return this == o || (o instanceof CollabRequest r && id != null && id.equals(r.id)); }
    @Override public int hashCode() { return getClass().hashCode(); }
}