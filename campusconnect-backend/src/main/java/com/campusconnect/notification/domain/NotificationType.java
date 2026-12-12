package com.campusconnect.notification.domain;

public enum NotificationType {
    NEW_FOLLOWER, COLLAB_REQUESTED, COLLAB_ACCEPTED, COLLAB_REJECTED, POST_LIKED, COMMENT_ADDED,
    MESSAGE_RECEIVED      // V2: in the CHECK constraint already, no producer yet
}