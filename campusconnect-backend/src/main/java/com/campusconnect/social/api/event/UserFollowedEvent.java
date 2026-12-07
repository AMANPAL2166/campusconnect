package com.campusconnect.social.api.event;

/** Published only when a follow row was really inserted. The notification module will listen (later branch). */
public record UserFollowedEvent(long followerId, long followeeId) {}