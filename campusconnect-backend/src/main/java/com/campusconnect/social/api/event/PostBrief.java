package com.campusconnect.social.api;

/**
 * What other modules may know about a post. collabStatus is "OPEN", "CLOSED" or null (not a collaboration post).
 * A String, not the enum: the enum lives in social.domain, which other modules must not import.
 */
public record PostBrief(long id, long authorId, String contentPreview, String collabStatus) {}