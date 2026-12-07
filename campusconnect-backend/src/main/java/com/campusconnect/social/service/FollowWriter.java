package com.campusconnect.social.service;

import com.campusconnect.social.repository.FollowRepository;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Separate bean so the transaction is REAL and ends before FollowService catches a duplicate-key error
 * (Phase D/E: a constraint violation poisons the surrounding transaction, so we catch it OUTSIDE).
 */
@Component
class FollowWriter {

    private final FollowRepository follows;

    FollowWriter(FollowRepository follows) { this.follows = follows; }

    @Transactional
    void insert(long follower, long followee) { follows.insert(follower, followee); }

    @Transactional
    void remove(long follower, long followee) { follows.remove(follower, followee); }   // 0 rows is fine
}