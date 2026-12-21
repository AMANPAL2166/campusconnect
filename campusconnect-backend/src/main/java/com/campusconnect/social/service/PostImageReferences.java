package com.campusconnect.social.service;

import com.campusconnect.common.storage.ImageKeyReferences;
import com.campusconnect.social.repository.PostRepository;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.util.Collection;
import java.util.HashSet;
import java.util.Set;

/** Only LIVE posts count: the image of a soft-deleted post whose async delete failed becomes an orphan on purpose. */
@Component
class PostImageReferences implements ImageKeyReferences {

    private final PostRepository posts;

    PostImageReferences(PostRepository posts) { this.posts = posts; }

    @Override
    @Transactional(readOnly = true)
    public Set<String> referenced(Collection<String> keys) {
        return keys.isEmpty() ? Set.of() : new HashSet<>(posts.findLiveImageKeys(keys));
    }
}