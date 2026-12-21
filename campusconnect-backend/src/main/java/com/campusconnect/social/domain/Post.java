package com.campusconnect.social.domain;

import jakarta.persistence.*;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.annotations.SQLRestriction;
import org.hibernate.type.SqlTypes;

import java.time.Instant;
import java.time.temporal.ChronoUnit;

/**
 * @SQLRestriction hides soft-deleted rows from every JPA/JPQL query automatically (Phase E).
 * WARNING: native queries bypass it. Every native query on posts must filter deleted_at by hand.
 * (Needs Hibernate 6.3+ = Spring Boot 3.2+. On older versions use @Where.)
 */
@Entity
@Table(name = "posts")
@SQLRestriction("deleted_at IS NULL")
public class Post {

    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "author_id", nullable = false, updatable = false)
    private Long authorId;                         // plain id: no Java link to the auth module

    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)                // VARCHAR + CHECK column, not a native ENUM
    @Column(nullable = false, length = 15)
    private PostType type;

    @Column(nullable = false, length = 2000)
    private String content;

    @Column(name = "image_key", length = 255)
    private String imageKey;

    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(name = "collab_status", length = 10)
    private CollabStatus collabStatus;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt = Instant.now().truncatedTo(ChronoUnit.MICROS);   // DATETIME(6) keeps micros only

    @Column(name = "deleted_at")
    private Instant deletedAt;

    protected Post() {}

    public Post(Long authorId, PostType type, String content, CollabStatus collabStatus) {
        this(authorId, type, content, null, collabStatus);
    }

    public Post(Long authorId, PostType type, String content, String imageKey, CollabStatus collabStatus) {
        this.authorId = authorId;
        this.type = type;
        this.content = content;
        this.imageKey = imageKey;
        this.collabStatus = collabStatus;
    }

    public Long getId() { return id; }
    public Long getAuthorId() { return authorId; }
    public PostType getType() { return type; }
    public String getContent() { return content; }
    public String getImageKey() { return imageKey; }
    public CollabStatus getCollabStatus() { return collabStatus; }
    public Instant getCreatedAt() { return createdAt; }
    public Instant getDeletedAt() { return deletedAt; }

    public void setCollabStatus(CollabStatus s) { this.collabStatus = s; }

    @Override public boolean equals(Object o) { return this == o || (o instanceof Post p && id != null && id.equals(p.id)); }
    @Override public int hashCode() { return getClass().hashCode(); }
}