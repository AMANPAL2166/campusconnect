
package com.campusconnect.profile.repository;

import com.campusconnect.profile.domain.Profile;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Collection;
import java.util.List;

public interface ProfileRepository extends JpaRepository<Profile, Long> {

    @Query("select p.avatarKey from Profile p where p.avatarKey in :keys")
    List<String> findAvatarKeys(@Param("keys") Collection<String> keys);
}
