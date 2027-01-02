package com.setupsworks.marunthagam.modules.inventory.service;

import java.util.List;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.inventory.repository.ReconciliationQueries;
import com.setupsworks.marunthagam.security.TenantContext;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Applies the MRP revisions whose day has come, just after midnight and then every hour (in case the server was down). Each tenant is
 * handled as that tenant; one failing never stops the others. Safe on several instances: the revision row is locked.
 */
@Component
public class MrpRevisionJob {

    private static final Logger log = LoggerFactory.getLogger(MrpRevisionJob.class);

    private final ReconciliationQueries tenants;
    private final MrpRevisionService service;

    MrpRevisionJob(ReconciliationQueries tenants, MrpRevisionService service) {
        this.tenants = tenants;
        this.service = service;
    }

    @Scheduled(cron = "${meno.inventory.mrp-revision.cron:0 1 * * * *}", zone = "Asia/Kolkata")
    void run() {
        List<UUID> active;
        try {
            active = TenantContext.callAsSystem(tenants::activeTenantIds);
        } catch (RuntimeException e) {
            log.error("MRP revisions could not list tenants", e);
            return;
        }
        for (UUID tenantId : active) {
            try {
                TenantContext.callAs(tenantId, null, service::applyDue);
            } catch (RuntimeException e) {
                log.error("MRP revisions failed for tenant {}", tenantId, e);
            }
        }
    }
}
