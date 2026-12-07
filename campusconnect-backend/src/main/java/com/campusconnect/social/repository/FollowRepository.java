package com.campusconnect.social.repository;

import com.campusconnect.social.domain.Follow;
import com.campusconnect.social.domain.FollowId;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.*;
import org.springframework.data.repository.query.Param;

import java.util.Collection;
import java.util.List;

public interface FollowRepository extends JpaRepository<Follow, FollowId> {

    /** Plain INSERT on purpose: a duplicate must RAISE, so the service can tell "created" from "already there". */
    @Modifying
    @Query(value = "INSERT INTO follows (follower_id, followee_id) VALUES (:follower, :followee)", nativeQuery = true)
    void insert(@Param("follower") Long follower, @Param("followee") Long followee);

    @Modifying
    @Query("delete from Follow f where f.id.followerId = :follower and f.id.followeeId = :followee")
    int remove(@Param("follower") Long follower, @Param("followee") Long followee);

    // PK prefix scan, covering (no table rows touched).
    @Query("select f.id.followeeId from Follow f where f.id.followerId = :me")
    List<Long> findFolloweeIds(@Param("me") Long me);

    // Which of these (<= 51) users do I follow? Exact PK lookups.
    @Query("select f.id.followeeId from Follow f where f.id.followerId = :me and f.id.followeeId in :ids")
    List<Long> findFollowedAmong(@Param("me") Long me, @Param("ids") Collection<Long> ids);

    // idx_follows_followee, backwards by follower id, covering.
    @Query("select f.id.followerId from Follow f where f.id.followeeId = :userId and f.id.followerId < :before "
            + "order by f.id.followerId desc")
    List<Long> findFollowerIds(@Param("userId") Long userId, @Param("before") Long before, Pageable page);

    // PK, backwards by followee id, covering.
    @Query("select f.id.followeeId from Follow f where f.id.followerId = :userId and f.id.followeeId < :before "
            + "order by f.id.followeeId desc")
    List<Long> findFollowingIds(@Param("userId") Long userId, @Param("before") Long before, Pageable page);

    long countByIdFolloweeId(Long followeeId);   // followers
    long countByIdFollowerId(Long followerId);   // following
}