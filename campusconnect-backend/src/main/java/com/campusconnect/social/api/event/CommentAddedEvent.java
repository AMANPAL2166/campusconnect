package com.campusconnect.social.api.event;

/** Published when someone else comments on a post. */
public record CommentAddedEvent(long commentId, long commenterId, long postId, long postAuthorId) {}