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
 * The nightly stock reconciliation (DATA_MODEL.md "Ledger = balance"). Lists the active tenants as the system (the one
 * tenant-less case TenantContext allows, like ImportSweeper), then checks each tenant AS that tenant, so RLS and the
 * audit trail see the right tenant. One tenant failing never stops the others; failures are logged by tenant id only.
 * Safe on several instances: the service takes a per-tenant advisory lock. Switch off with
 * {@code meno.inventory.reconciliation.enabled=false}; the time is {@code meno.inventory.reconciliation.cron}.
 */
@Component
public class ReconciliationJob {

    private static final Logger log = LoggerFactory.getLogger(ReconciliationJob.class);

    private final ReconciliationQueries store;
    private final ReconciliationService service;
    private final ReconciliationProperties properties;

    ReconciliationJob(ReconciliationQueries store, ReconciliationService service, ReconciliationProperties properties) {
        this.store = store;
        this.service = service;
        this.properties = properties;
    }

    @Scheduled(cron = "${meno.inventory.reconciliation.cron:0 30 2 * * *}",
            zone = "${meno.inventory.reconciliation.zone:Asia/Kolkata}")
    void run() {
        if (!properties.enabled()) {
            return;
        }
        runAllTenants();
    }

    /** Checks every active tenant; returns how many were checked (not skipped by the lock, not failed). */
    public int runAllTenants() {
        List<UUID> tenants;
        try {
            tenants = TenantContext.callAsSystem(store::activeTenantIds);
        } catch (RuntimeException e) {
            log.error("stock reconciliation could not list tenants", e);
            return 0;
        }
        int checked = 0;
        for (UUID tenantId : tenants) {
            try {
                if (TenantContext.callAs(tenantId, null, service::runScheduled).isPresent()) {
                    checked++;
                }
            } catch (RuntimeException e) {
                log.error("stock reconciliation failed for tenant {}", tenantId, e);
            }
        }
        return checked;
    }
}
