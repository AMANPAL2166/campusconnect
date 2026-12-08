package com.campusconnect.social.service;

import com.campusconnect.social.repository.PostLikeRepository;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/** Separate bean so the transaction really ends before LikeService catches a duplicate-key error (Phase D/E). */
@Component
class LikeWriter {

    private final PostLikeRepository likes;

    LikeWriter(PostLikeRepository likes) { this.likes = likes; }

    @Transactional
    void insert(long postId, long userId) { likes.insert(postId, userId); }

    @Transactional
    void remove(long postId, long userId) { likes.remove(postId, userId); }     // 0 rows is fine
}