package com.campusconnect.social.domain;

import jakarta.persistence.*;
import org.hibernate.annotations.SQLRestriction;

import java.time.Instant;
import java.time.temporal.ChronoUnit;

/** Soft-deleted comments are hidden from JPA queries. Native queries must filter deleted_at by hand. */
@Entity
@Table(name = "comments")
@SQLRestriction("deleted_at IS NULL")
public class Comment {

    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "post_id", nullable = false, updatable = false)
    private Long postId;

    @Column(name = "author_id", nullable = false, updatable = false)
    private Long authorId;

    @Column(nullable = false, length = 1000)
    private String content;

    @Column(name = "deleted_at")
    private Instant deletedAt;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt = Instant.now().truncatedTo(ChronoUnit.MICROS);

    protected Comment() {}

    public Comment(Long postId, Long authorId, String content) {
        this.postId = postId;
        this.authorId = authorId;
        this.content = content;
    }

    public Long getId() { return id; }
    public Long getPostId() { return postId; }
    public Long getAuthorId() { return authorId; }
    public String getContent() { return content; }
    public Instant getCreatedAt() { return createdAt; }

    @Override public boolean equals(Object o) { return this == o || (o instanceof Comment c && id != null && id.equals(c.id)); }
    @Override public int hashCode() { return getClass().hashCode(); }
}