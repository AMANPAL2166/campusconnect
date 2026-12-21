package com.campusconnect.profile.service;

import com.campusconnect.common.storage.ImageKeyReferences;
import com.campusconnect.profile.repository.ProfileRepository;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.util.Collection;
import java.util.HashSet;
import java.util.Set;

@Component
class AvatarKeyReferences implements ImageKeyReferences {

    private final ProfileRepository profiles;

    AvatarKeyReferences(ProfileRepository profiles) { this.profiles = profiles; }

    @Override
    @Transactional(readOnly = true)
    public Set<String> referenced(Collection<String> keys) {
        return keys.isEmpty() ? Set.of() : new HashSet<>(profiles.findAvatarKeys(keys));
    }
}