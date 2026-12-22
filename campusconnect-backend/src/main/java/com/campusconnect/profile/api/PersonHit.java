package com.campusconnect.profile.api;

import java.util.List;

/** One search result card. No email, no role. */
public record PersonHit(long id, String displayName, String avatarUrl, String department,
                        Integer yearOfStudy, List<String> skills) {}