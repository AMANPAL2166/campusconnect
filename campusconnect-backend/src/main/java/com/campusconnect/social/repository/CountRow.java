package com.campusconnect.social.repository;

/** One row of "post_id -> count" from a GROUP BY. */
public interface CountRow {
    Long getPostId();
    Long getCnt();
}