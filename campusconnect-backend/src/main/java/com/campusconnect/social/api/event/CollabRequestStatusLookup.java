package com.campusconnect.social.api;

import java.util.Collection;
import java.util.Map;

/**
 * SPI: social DEFINES it, the collaboration module IMPLEMENTS it. That keeps the arrow collaboration -> social
 * (no cycle), while post cards can still show "Request sent".
 */
public interface CollabRequestStatusLookup {
    /** postId -> the viewer's LATEST request status for that post ("PENDING", ...). Posts with no request are absent. */
    Map<Long, String> statusesForViewer(long viewerId, Collection<Long> postIds);
}