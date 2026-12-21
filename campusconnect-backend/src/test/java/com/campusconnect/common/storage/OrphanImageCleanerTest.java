package com.campusconnect.common.storage;

import com.campusconnect.common.storage.InMemoryFileStorage;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class OrphanImageCleanerTest {

    private static final StorageProperties PROPS =
            new StorageProperties("", "us-east-1", "b", "k", "s", "", true, 24, 10, 2_097_152L);

    private InMemoryFileStorage storageWithOldObject(String key) {
        InMemoryFileStorage s = new InMemoryFileStorage();
        s.put(key, new byte[]{1}, "image/png");
        s.backdate(key, Instant.now().minus(48, ChronoUnit.HOURS));
        return s;
    }

    @Test
    void noCheckersRegistered_deletesNothing() {
        InMemoryFileStorage s = storageWithOldObject("posts/a.png");
        assertThat(new OrphanImageCleaner(s, List.of(), PROPS).run(Instant.now())).isZero();
        assertThat(s.exists("posts/a.png")).isTrue();
    }

    @Test
    void aFailingChecker_abortsTheRun_andDeletesNothing() {
        InMemoryFileStorage s = storageWithOldObject("posts/a.png");
        ImageKeyReferences broken = keys -> { throw new IllegalStateException("db down"); };
        assertThatThrownBy(() -> new OrphanImageCleaner(s, List.of(broken), PROPS).run(Instant.now()))
                .isInstanceOf(IllegalStateException.class);
        assertThat(s.exists("posts/a.png")).isTrue();               // unknown means KEEP
    }

    @Test
    void oldUnreferenced_isDeleted_oldReferenced_isKept() {
        InMemoryFileStorage s = storageWithOldObject("posts/orphan.png");
        s.put("posts/used.png", new byte[]{1}, "image/png");
        s.backdate("posts/used.png", Instant.now().minus(48, ChronoUnit.HOURS));
        ImageKeyReferences usesOne = keys -> keys.contains("posts/used.png") ? Set.of("posts/used.png") : Set.of();

        assertThat(new OrphanImageCleaner(s, List.of(usesOne), PROPS).run(Instant.now())).isEqualTo(1);
        assertThat(s.exists("posts/orphan.png")).isFalse();
        assertThat(s.exists("posts/used.png")).isTrue();
    }
}