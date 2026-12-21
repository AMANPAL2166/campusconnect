package com.campusconnect.common.storage;

import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

/**
 * Phase D rule: never call storage inside a DB transaction. AFTER_COMMIT means the post/avatar row has really changed;
 * @Async keeps the (up to 10 s) storage call off the request thread.
 * If the JVM dies in between, the object is an orphan, and OrphanImageCleaner removes it.
 */
@Component
class ImageDiscardListener {

    private final FileStorage storage;

    ImageDiscardListener(FileStorage storage) { this.storage = storage; }

    @Async
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    void on(ImageDiscardedEvent e) { storage.deleteQuietly(e.key()); }
}