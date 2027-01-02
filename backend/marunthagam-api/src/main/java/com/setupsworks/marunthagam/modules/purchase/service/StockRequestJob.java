package com.setupsworks.marunthagam.modules.purchase.service;

import java.util.UUID;

import com.setupsworks.marunthagam.modules.purchase.repository.StockRequestRepository;
import com.setupsworks.marunthagam.security.TenantContext;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** Every 15 minutes (configurable), for every business with a waiting request (CRM-11). One business failing does not stop the others. */
@Component
class StockRequestJob {

    private static final Logger log = LoggerFactory.getLogger(StockRequestJob.class);

    private final StockRequestRepository requests;
    private final StockRequestService service;

    StockRequestJob(StockRequestRepository requests, StockRequestService service) {
        this.requests = requests;
        this.service = service;
    }

    @Scheduled(cron = "${meno.crm.stock-request.cron:0 */15 * * * *}", zone = "Asia/Kolkata")
    void run() {
        for (UUID tenantId : TenantContext.callAsSystem(requests::findTenantsWaiting)) {
            try {
                TenantContext.callAs(tenantId, null, service::checkTenant);
            } catch (RuntimeException e) {
                log.error("stock request check failed for tenant {}", tenantId, e);
            }
        }
    }
}
