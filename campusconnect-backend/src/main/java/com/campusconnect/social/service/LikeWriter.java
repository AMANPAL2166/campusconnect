package com.campusconnect.social.service;

import com.campusconnect.social.api.event.PostLikedEvent;
import com.campusconnect.social.repository.PostLikeRepository;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

@Component
class LikeWriter {

    private final PostLikeRepository likes;
    private final ApplicationEventPublisher events;

    LikeWriter(PostLikeRepository likes, ApplicationEventPublisher events) {
        this.likes = likes; this.events = events;
    }

    @Transactional
    void insert(long postId, long userId, long postAuthorId) {
        likes.insert(postId, userId);                                      // duplicate raises => no event
        if (postAuthorId != userId) {                                      // liking your own post: no notification
            events.publishEvent(new PostLikedEvent(userId, postId, postAuthorId));
        }
    }

    @Transactional
    void remove(long postId, long userId) { likes.remove(postId, userId); }
}