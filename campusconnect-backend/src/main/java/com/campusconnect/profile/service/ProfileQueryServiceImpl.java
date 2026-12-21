
package com.campusconnect.profile.service;

import com.campusconnect.common.storage.ImageUrls;
import com.campusconnect.profile.api.ProfileDetails;
import com.campusconnect.profile.api.ProfileQueryService;
import com.campusconnect.profile.api.ProfileSummary;
import com.campusconnect.profile.domain.Profile;
import com.campusconnect.profile.repository.ProfileRepository;
import com.campusconnect.profile.repository.UserSkillRepository;
import com.campusconnect.profile.repository.UserSkillRow;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.*;

@Service
class ProfileQueryServiceImpl implements ProfileQueryService {

    private final ProfileRepository profiles;
    private final UserSkillRepository userSkills;
    private final ImageUrls imageUrls;

    ProfileQueryServiceImpl(
            ProfileRepository profiles,
            UserSkillRepository userSkills,
            ImageUrls imageUrls
    ) {
        this.profiles = profiles;
        this.userSkills = userSkills;
        this.imageUrls = imageUrls;
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<ProfileDetails> getDetails(long userId) {

        return profiles.findById(userId).map(p -> {

            SkillLists lists = SkillLists.from(
                    userSkills.findRows(userId)
            );

            return new ProfileDetails(
                    p.getUserId(),
                    p.getDisplayName(),
                    p.getBio(),
                    p.getDepartment(),
                    p.getYearOfStudy(),
                    p.getGraduationYear(),
                    p.getDesignation(),
                    imageUrls.url(p.getAvatarKey()),
                    lists.skills(),
                    lists.interests()
            );
        });
    }

    @Override
    @Transactional(readOnly = true)
    public Map<Long, ProfileSummary> getSummaries(Collection<Long> userIds) {

        if (userIds.isEmpty()) {
            return Map.of();
        }

        Map<Long, ProfileSummary> out = new HashMap<>();

        for (Profile p : profiles.findAllById(new HashSet<>(userIds))) {

            out.put(
                    p.getUserId(),
                    new ProfileSummary(
                            p.getUserId(),
                            p.getDisplayName(),
                            p.getDepartment(),
                            imageUrls.url(p.getAvatarKey())
                    )
            );
        }

        return out;
    }

    @Override
    @Transactional(readOnly = true)
    public Map<Long, List<String>> getSkills(Collection<Long> userIds) {

        if (userIds.isEmpty()) {
            return Map.of();
        }

        Map<Long, List<String>> out = new HashMap<>();

        for (UserSkillRow r :
                userSkills.findSkillsOfUsers(new HashSet<>(userIds))) {

            out.computeIfAbsent(r.userId(), k -> new ArrayList<>())
                    .add(r.name());
        }

        out.values().forEach(Collections::sort);

        return out;
    }
}
