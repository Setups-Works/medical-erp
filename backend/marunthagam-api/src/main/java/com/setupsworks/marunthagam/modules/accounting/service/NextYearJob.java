package com.setupsworks.marunthagam.modules.accounting.service;

import java.util.UUID;

import com.setupsworks.marunthagam.modules.accounting.repository.YearClosingRepository;
import com.setupsworks.marunthagam.security.TenantContext;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Starts the next financial year of every active business shortly before the current one ends, so billing does not stop on
 * the first day of the new year because nobody pressed the button. The old year stays open until the owner closes it.
 */
@Component
class NextYearJob {

    private static final Logger log = LoggerFactory.getLogger(NextYearJob.class);

    private final YearClosingRepository closings;
    private final YearClosingService service;
    private final YearClosingService.Properties properties;

    NextYearJob(YearClosingRepository closings, YearClosingService service, YearClosingService.Properties properties) {
        this.closings = closings;
        this.service = service;
        this.properties = properties;
    }

    @Scheduled(cron = "${meno.accounting.year-closing.auto-start-cron:0 20 0 * * *}", zone = "Asia/Kolkata")
    void run() {
        if (!properties.autoStart()) {
            return;
        }
        for (UUID tenantId : TenantContext.callAsSystem(closings::activeTenantIds)) {
            try {
                TenantContext.callAs(tenantId, null, service::startDue);
            } catch (RuntimeException e) {
                log.error("starting the next financial year failed for tenant {}", tenantId, e);
            }
        }
    }
}
