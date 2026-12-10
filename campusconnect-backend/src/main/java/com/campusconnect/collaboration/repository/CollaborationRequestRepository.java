package com.campusconnect.collaboration.repository;

import com.campusconnect.collaboration.domain.CollabRequest;
import com.campusconnect.collaboration.domain.RequestStatus;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.*;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface CollaborationRequestRepository extends JpaRepository<CollabRequest, Long> {

    /**
     * THE state machine: compare-and-set. Returns 1 for the single caller who moves PENDING -> `to`, 0 for everyone else.
     * clearAutomatically: after a bulk update the persistence context would still hold the stale PENDING entity.
     */
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("update CollabRequest r set r.status = :to, r.decidedAt = :now "
            + "where r.id = :id and r.status = com.campusconnect.collaboration.domain.RequestStatus.PENDING")
    int decide(@Param("id") Long id, @Param("to") RequestStatus to, @Param("now") Instant now);

    // Scalar query: always hits the DB, never the first-level cache (so it shows the WINNER's status).
    @Query("select r.status from CollabRequest r where r.id = :id")
    Optional<RequestStatus> findStatus(@Param("id") Long id);

    boolean existsByPostIdAndRequesterIdAndStatus(Long postId, Long requesterId, RequestStatus status);

    // Author inbox. Plan: idx_collab_post_status (post_id, status, id): equality, equality, then ordered by id.
    List<CollabRequest> findByPostIdAndStatusAndIdLessThanOrderByIdDesc(Long postId, RequestStatus status, Long before, Pageable page);

    // Without a status filter: idx_collab_post_status prefix (post_id), small result sorted by MySQL (Phase E note).
    List<CollabRequest> findByPostIdAndIdLessThanOrderByIdDesc(Long postId, Long before, Pageable page);

    // My requests. Plan: idx_collab_requester (requester_id, id), already ordered.
    List<CollabRequest> findByRequesterIdAndIdLessThanOrderByIdDesc(Long requesterId, Long before, Pageable page);

    List<CollabRequest> findByRequesterIdAndStatusAndIdLessThanOrderByIdDesc(Long requesterId, RequestStatus status, Long before, Pageable page);

    // Viewer's requests among <= 50 posts. ORDER BY id ASC: the caller lets later rows overwrite earlier ones, so LATEST wins.
    @Query("select new com.campusconnect.collaboration.repository.RequestStatusRow(r.postId, r.status) "
            + "from CollabRequest r where r.requesterId = :me and r.postId in :postIds order by r.id")
    List<RequestStatusRow> findStatusRows(@Param("me") Long me, @Param("postIds") Collection<Long> postIds);
}