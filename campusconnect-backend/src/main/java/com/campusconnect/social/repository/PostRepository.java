package com.campusconnect.social.repository;

import com.campusconnect.social.domain.Post;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.*;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.Collection;
import java.util.List;

/** Also owns post_skills: those rows are part of a post (same aggregate), so no separate repository. */
public interface PostRepository extends JpaRepository<Post, Long> {

    // Campus feed. Plan: PRIMARY key range, backwards, stops after limit+1 rows. @SQLRestriction adds "deleted_at IS NULL".
    List<Post> findByIdLessThanOrderByIdDesc(Long before, Pageable page);

    // Profile posts. Plan: idx_posts_author (author_id, id), already ordered by id.
    List<Post> findByAuthorIdAndIdLessThanOrderByIdDesc(Long authorId, Long before, Pageable page);

    /** Compare-and-set: 1 for the caller who deletes it, 0 if it was already gone. */
    @Modifying
    @Query("update Post p set p.deletedAt = :now where p.id = :id and p.deletedAt is null")
    int softDelete(@Param("id") Long id, @Param("now") Instant now);

    @Modifying
    @Query(value = "INSERT INTO post_skills (post_id, skill_id) VALUES (:postId, :skillId)", nativeQuery = true)
    void addSkill(@Param("postId") Long postId, @Param("skillId") Long skillId);

    @Query(value = "SELECT post_id AS postId, skill_id AS skillId FROM post_skills WHERE post_id IN (:postIds)",
            nativeQuery = true)
    List<PostSkillRow> findSkillRows(@Param("postIds") Collection<Long> postIds);

    // Following feed. Always includes the viewer's own id, so the IN list is never empty.
    List<Post> findByAuthorIdInAndIdLessThanOrderByIdDesc(Collection<Long> authorIds, Long before, Pageable page);

    long countByAuthorId(Long authorId);   // @SQLRestriction hides deleted posts; uses idx_posts_author

    // JPQL, so @SQLRestriction applies: only keys of LIVE posts count as "in use". Plan: idx_posts_image_key.
    @Query("select p.imageKey from Post p where p.imageKey in :keys")
    List<String> findLiveImageKeys(@Param("keys") Collection<String> keys);
}