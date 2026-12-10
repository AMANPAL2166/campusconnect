package com.campusconnect.profile.api;

import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;

public interface ProfileQueryService {

    Optional<ProfileDetails> getDetails(long userId);

    /** ONE query for many users (feed N+1 fix, Phase D). Unknown ids are simply missing from the map. */
    Map<Long, ProfileSummary> getSummaries(Collection<Long> userIds);
    /** ONE query: userId -> skill names (kind = SKILL only, sorted). Users without skills are absent from the map. */
    Map<Long, List<String>> getSkills(Collection<Long> userIds);

}