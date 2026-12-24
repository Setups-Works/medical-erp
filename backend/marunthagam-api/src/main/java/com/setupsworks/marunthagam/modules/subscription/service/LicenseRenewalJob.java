package com.setupsworks.marunthagam.modules.subscription.service;

import java.time.Clock;
import java.time.LocalDate;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.subscription.repository.LicenseStore;
import com.setupsworks.marunthagam.security.TenantContext;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** LIC-10: puts waiting renewals in charge on their start date. Safe on every instance (one lock per business). */
@Component
class LicenseRenewalJob {

    private static final Logger log = LoggerFactory.getLogger(LicenseRenewalJob.class);

    private final LicenseStore licenses;
    private final LicenseActivationService activation;
    private final Clock clock;

    LicenseRenewalJob(LicenseStore licenses, LicenseActivationService activation, Clock clock) {
        this.licenses = licenses;
        this.activation = activation;
        this.clock = clock;
    }

    @Scheduled(cron = "${meno.subscription.license.renewal-cron:0 5 * * * *}")
    void run() {
        for (UUID tenantId : TenantContext.callAsSystem(() -> licenses.tenantsWithDueRenewal(LocalDate.now(clock)))) {
            try {
                activation.promoteIfDue(tenantId);
            } catch (RuntimeException e) {
                log.warn("Couldn't start a waiting license renewal", e);
            }
        }
    }
}
