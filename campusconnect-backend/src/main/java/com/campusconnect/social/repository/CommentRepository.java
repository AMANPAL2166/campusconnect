package com.campusconnect.social.repository;

import com.campusconnect.social.domain.Comment;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.*;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.Collection;
import java.util.List;

public interface CommentRepository extends JpaRepository<Comment, Long> {

    // Plan: idx_comments_post (post_id, id), already ordered. @SQLRestriction adds deleted_at IS NULL.
    List<Comment> findByPostIdAndIdGreaterThanOrderByIdAsc(Long postId, Long after, Pageable page);

    /** Compare-and-set: 1 for the caller who deletes it, 0 if it was already gone. */
    @Modifying
    @Query("update Comment c set c.deletedAt = :now where c.id = :id and c.deletedAt is null")
    int softDelete(@Param("id") Long id, @Param("now") Instant now);

    // NATIVE: @SQLRestriction does NOT apply, so "deleted_at IS NULL" is written by hand (Phase E warning).
    @Query(value = "SELECT post_id AS postId, COUNT(*) AS cnt FROM comments "
            + "WHERE post_id IN (:ids) AND deleted_at IS NULL GROUP BY post_id", nativeQuery = true)
    List<CountRow> countByPosts(@Param("ids") Collection<Long> ids);
}