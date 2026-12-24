package com.setupsworks.marunthagam.modules.reporting.service;

import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.reporting.repository.FraudStore;
import com.setupsworks.marunthagam.security.TenantContext;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** Every night after midnight (India time): checks yesterday's activity against every business's fraud rules (SEC-05). One business failing does not stop the others; running twice raises nothing twice. */
@Component
class FraudDetectionJob {

    private static final Logger log = LoggerFactory.getLogger(FraudDetectionJob.class);

    private final FraudStore store;
    private final FraudDetectionService service;
    private final Clock clock;

    FraudDetectionJob(FraudStore store, FraudDetectionService service, Clock clock) {
        this.store = store;
        this.service = service;
        this.clock = clock;
    }

    @Scheduled(cron = "${meno.reporting.fraud.cron:0 30 1 * * *}", zone = "Asia/Kolkata")
    void run() {
        LocalDate yesterday = LocalDate.now(clock.withZone(ZoneId.of("Asia/Kolkata"))).minusDays(1);
        List<UUID> tenants = TenantContext.callAsSystem(store::tenants);
        for (UUID tenantId : tenants) {
            try {
                TenantContext.callAs(tenantId, null, () -> service.evaluate(tenantId, yesterday));
            } catch (RuntimeException e) {
                log.error("fraud check failed for tenant {}", tenantId, e);
            }
        }
    }
}
