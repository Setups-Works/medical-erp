package com.setupsworks.marunthagam.modules.audit.service;

import java.util.List;

import com.setupsworks.marunthagam.modules.audit.repository.AuditLogStore;
import com.setupsworks.marunthagam.modules.audit.repository.AuditLogStore.MonthPartition;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Keeps {@code audit_log} partitions created ahead of time, so entries never pile up in the default partition (a
 * month with rows there can't be added later). Runs at start-up and daily; safe on several instances at once (the
 * database function takes an advisory lock and skips months that exist). A failure is logged, never fatal: entries
 * still land in the default partition, so nothing is lost.
 */
@Component
class AuditPartitionJob {

    private static final Logger log = LoggerFactory.getLogger(AuditPartitionJob.class);

    private final AuditLogStore store;
    private final AuditPartitionProperties properties;

    AuditPartitionJob(AuditLogStore store, AuditPartitionProperties properties) {
        this.store = store;
        this.properties = properties;
    }

    @EventListener(ApplicationReadyEvent.class)
    void onStartup() {
        run();
    }

    @Scheduled(cron = "${meno.audit.partitions.cron:0 30 2 * * *}", zone = "UTC")
    void run() {
        if (!properties.enabled()) {
            return;
        }
        try {
            List<MonthPartition> months = store.ensureMonths(properties.monthsAhead());
            for (MonthPartition m : months) {
                if (m.created()) {
                    log.info("audit_log partition created for {}", m.month());
                } else if (m.blocked()) {
                    log.error("audit_log partition for {} can't be created: audit_log_default already holds rows "
                            + "for that month; move them out, then the next run adds the month", m.month());
                }
            }
        } catch (RuntimeException e) {
            log.error("audit_log partition upkeep failed; entries keep landing in audit_log_default", e);
        }
    }
}
