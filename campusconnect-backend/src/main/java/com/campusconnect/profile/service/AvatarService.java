package com.campusconnect.profile.service;

import com.campusconnect.common.ratelimit.FixedWindowLimiter;
import com.campusconnect.common.security.AuthenticatedUser;
import com.campusconnect.common.storage.ImageUploader;
import com.campusconnect.common.storage.StorageProperties;
import com.campusconnect.profile.api.ProfileDetails;
import com.campusconnect.profile.api.ProfileQueryService;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import java.time.Duration;

/** NOT @Transactional: slow image work and storage I/O happen BEFORE the short transaction (Phase D, D3). */
@Service
public class AvatarService {

    private static final int AVATAR_MAX_SIDE = 512;

    private final ImageUploader images;
    private final AvatarWriter writer;
    private final ProfileQueryService queries;
    private final FixedWindowLimiter limiter;

    AvatarService(ImageUploader images, AvatarWriter writer, ProfileQueryService queries, StorageProperties props) {
        this.images = images;
        this.writer = writer;
        this.queries = queries;
        this.limiter = new FixedWindowLimiter(props.avatarUploadsPerHour(), Duration.ofHours(1), 50_000);
    }

    /** Target is ALWAYS the caller (JWT). Order: upload first, DB second: a dangling file is cheaper than a row pointing to nothing. */
    public ProfileDetails replace(AuthenticatedUser me, MultipartFile file) {
        return uploadAvatar(me.id(), file);
    }

    /** Idempotent: no avatar is still success. */
    public void remove(long userId) {
        writer.swap(userId, null);
    }

    public ProfileDetails uploadAvatar(long userId, MultipartFile file) {
        limiter.acquireOrThrow(String.valueOf(userId));
        String key = images.upload(file, "avatars", AVATAR_MAX_SIDE);
        try {
            writer.swap(userId, key);
        } catch (RuntimeException e) {
            images.discardQuietly(key);          // the DB did not take it: best-effort cleanup (the cleaner is the safety net)
            throw e;
        }
        return queries.getDetails(userId).orElseThrow();
    }

    public ProfileDetails deleteAvatar(long userId) {
        writer.swap(userId, null);
        return queries.getDetails(userId).orElseThrow();
    }
}