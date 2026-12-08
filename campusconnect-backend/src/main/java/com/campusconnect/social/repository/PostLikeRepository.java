package com.campusconnect.social.repository;

import com.campusconnect.social.domain.PostLike;
import com.campusconnect.social.domain.PostLikeId;
import org.springframework.data.jpa.repository.*;
import org.springframework.data.repository.query.Param;

import java.util.Collection;
import java.util.List;

public interface PostLikeRepository extends JpaRepository<PostLike, PostLikeId> {

    /** Plain INSERT on purpose: a duplicate must RAISE, so the service knows "created" vs "already there" (same as follow). */
    @Modifying
    @Query(value = "INSERT INTO post_likes (post_id, user_id) VALUES (:postId, :userId)", nativeQuery = true)
    void insert(@Param("postId") Long postId, @Param("userId") Long userId);

    @Modifying
    @Query("delete from PostLike l where l.id.postId = :postId and l.id.userId = :userId")
    int remove(@Param("postId") Long postId, @Param("userId") Long userId);

    // Plan: PRIMARY (post_id, user_id), index-only. One query for the whole page.
    @Query(value = "SELECT post_id AS postId, COUNT(*) AS cnt FROM post_likes WHERE post_id IN (:ids) GROUP BY post_id",
            nativeQuery = true)
    List<CountRow> countByPosts(@Param("ids") Collection<Long> ids);

    // Plan: exact PRIMARY lookups, at most 50 of them.
    @Query("select l.id.postId from PostLike l where l.id.userId = :me and l.id.postId in :ids")
    List<Long> findLikedAmong(@Param("me") Long me, @Param("ids") Collection<Long> ids);
}