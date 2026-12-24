package com.setupsworks.marunthagam.modules.platform.service;

import com.setupsworks.marunthagam.security.TenantContext;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** Every five minutes: run the detection rules, then purge events past their keep window (SEC-07). */
@Component
class SecurityDetectionJob {

    private static final Logger log = LoggerFactory.getLogger(SecurityDetectionJob.class);

    private final SecurityMonitoringService monitoring;
    private final boolean enabled;

    SecurityDetectionJob(SecurityMonitoringService monitoring,
            @Value("${meno.security.detection.enabled:true}") boolean enabled) {
        this.monitoring = monitoring;
        this.enabled = enabled;
    }

    @Scheduled(cron = "${meno.security.detection.cron:0 */5 * * * *}", zone = "Asia/Kolkata")
    void run() {
        if (!enabled) {
            return;
        }
        try {
            TenantContext.runAsSystem(() -> {
                int opened = monitoring.evaluate();
                int purged = monitoring.purge();
                if (opened > 0 || purged > 0) {
                    log.info("security detection: {} alerts opened, {} old events purged", opened, purged);
                }
            });
        } catch (RuntimeException e) {
            log.error("security detection failed", e);
        }
    }
}
