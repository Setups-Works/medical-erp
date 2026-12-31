package com.setupsworks.marunthagam.modules.notification.service;

import java.util.UUID;

import com.setupsworks.marunthagam.modules.notification.repository.AlertDeliveryStore;
import com.setupsworks.marunthagam.security.TenantContext;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** Every hour, for every active business (NTF-05). One business failing does not stop the others. */
@Component
class AlertEvaluationJob {

    private static final Logger log = LoggerFactory.getLogger(AlertEvaluationJob.class);

    private final AlertDeliveryStore store;
    private final AlertEvaluationService service;
    private final AlertEvaluationProperties properties;

    AlertEvaluationJob(AlertDeliveryStore store, AlertEvaluationService service, AlertEvaluationProperties properties) {
        this.store = store;
        this.service = service;
        this.properties = properties;
    }

    @Scheduled(cron = "${meno.notification.alerts.cron:0 15 * * * *}", zone = "Asia/Kolkata")
    void run() {
        if (!properties.enabled()) {
            return;
        }
        for (UUID tenantId : TenantContext.callAsSystem(store::activeTenantIds)) {
            try {
                TenantContext.callAs(tenantId, null, () -> service.evaluate(tenantId));
            } catch (RuntimeException e) {
                log.error("alert evaluation failed for tenant {}", tenantId, e);
            }
        }
    }
}
