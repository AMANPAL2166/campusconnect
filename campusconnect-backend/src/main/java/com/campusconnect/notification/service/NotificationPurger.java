package com.campusconnect.notification.service;

import com.campusconnect.notification.repository.NotificationRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.time.temporal.ChronoUnit;

/**
 * Retention (Phase B): notifications are disposable. Deletes in batches of 1000, each batch its own short transaction.
 * With 2+ app instances every instance runs this: harmless (idempotent deletes), just redundant.
 * Deliberately NOT @Transactional.
 */
@Component
public class NotificationPurger {

    private static final Logger log = LoggerFactory.getLogger(NotificationPurger.class);
    private static final int BATCH = 1000;

    private final NotificationRepository notifications;
    private final long retentionDays;

    NotificationPurger(NotificationRepository notifications,
                       @Value("${app.notifications.retention-days:90}") long retentionDays) {
        this.notifications = notifications; this.retentionDays = retentionDays;
    }

    @Scheduled(cron = "${app.notifications.purge-cron:0 0 3 * * *}")
    void scheduled() {
        int deleted = purgeOlderThan(Instant.now().minus(retentionDays, ChronoUnit.DAYS));
        log.info("Notification purge removed {} rows older than {} days", deleted, retentionDays);
    }

    public int purgeOlderThan(Instant cutoff) {
        int total = 0, deleted;
        do {
            deleted = notifications.deleteBatchOlderThan(cutoff, BATCH);
            total += deleted;
        } while (deleted == BATCH);
        return total;
    }
}