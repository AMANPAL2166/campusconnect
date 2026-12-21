package com.campusconnect.common.storage;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.*;

/**
 * Safety net for crashes and failed deletes. Deletes an object only if ALL of these hold:
 *   older than the grace period (an upload whose DB commit is still in flight is never touched),
 *   NOT referenced by any live row (every registered ImageKeyReferences is asked).
 * Fail-safe by design: no checkers, or a checker that throws, means NOTHING is deleted.
 * A per-run cap limits the blast radius if a checker is ever wrong.
 */
@Component
public class OrphanImageCleaner {

    private static final Logger log = LoggerFactory.getLogger(OrphanImageCleaner.class);
    private static final List<String> PREFIXES = List.of("posts/", "avatars/");
    private static final int MAX_DELETES_PER_RUN = 1000;

    private final FileStorage storage;
    private final List<ImageKeyReferences> checkers;
    private final long graceHours;

    public OrphanImageCleaner(FileStorage storage, List<ImageKeyReferences> checkers, StorageProperties props) {
        this.storage = storage; this.checkers = checkers; this.graceHours = props.orphanGraceHours();
    }

    @Scheduled(cron = "${app.storage.orphan-cron:0 30 3 * * *}")
    void scheduled() {
        try {
            log.info("Orphan image cleanup removed {} objects", run(Instant.now()));
        } catch (RuntimeException e) {
            log.warn("Orphan image cleanup aborted, nothing more deleted: {}", e.getClass().getSimpleName());
        }
    }

    public int run(Instant now) {
        if (checkers.isEmpty()) {
            log.error("No ImageKeyReferences registered: refusing to delete anything");
            return 0;
        }
        Instant cutoff = now.minus(graceHours, ChronoUnit.HOURS);
        int[] deleted = {0};
        for (String prefix : PREFIXES) {
            storage.forEachPage(prefix, page -> {
                if (deleted[0] >= MAX_DELETES_PER_RUN) return;
                List<String> old = page.stream().filter(o -> o.lastModified().isBefore(cutoff)).map(StoredObject::key).toList();
                if (old.isEmpty()) return;
                Set<String> used = new HashSet<>();
                for (ImageKeyReferences c : checkers) used.addAll(c.referenced(old));     // a throw here aborts the run
                for (String key : old) {
                    if (!used.contains(key) && deleted[0] < MAX_DELETES_PER_RUN) {
                        storage.deleteQuietly(key);
                        deleted[0]++;
                    }
                }
            });
        }
        return deleted[0];
    }
}