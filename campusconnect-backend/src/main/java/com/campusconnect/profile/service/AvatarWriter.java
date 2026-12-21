
package com.campusconnect.profile.service;

import com.campusconnect.common.exception.ApiException;
import com.campusconnect.common.storage.ImageDiscardedEvent;
import com.campusconnect.profile.domain.Profile;
import com.campusconnect.profile.repository.ProfileRepository;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

@Component
class AvatarWriter {

    private final ProfileRepository profiles;
    private final ApplicationEventPublisher events;

    AvatarWriter(
            ProfileRepository profiles,
            ApplicationEventPublisher events
    ) {
        this.profiles = profiles;
        this.events = events;
    }

    @Transactional
    void swap(long userId, String newKeyOrNull) {

        Profile p = profiles.findById(userId)
                .orElseThrow(() -> ApiException.notFound(
                        "RESOURCE_NOT_FOUND",
                        "Profile not found"
                ));

        String old = p.getAvatarKey();

        p.setAvatarKey(newKeyOrNull);

        // Event is published inside transaction.
        // Image cleanup happens only after successful commit.
        if (old != null) {
            events.publishEvent(new ImageDiscardedEvent(old));
        }
    }
}
