package com.setupsworks.marunthagam.modules.party.service;

import java.util.UUID;

import com.setupsworks.marunthagam.modules.party.repository.PartyLicenceRepository;
import com.setupsworks.marunthagam.security.TenantContext;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** Once a day, for every active business (PTY-19). One business failing does not stop the others. */
@Component
class LicenceReminderJob {

    private static final Logger log = LoggerFactory.getLogger(LicenceReminderJob.class);

    private final PartyLicenceRepository licences;
    private final LicenceReminderService service;
    private final LicenceReminderProperties properties;

    LicenceReminderJob(PartyLicenceRepository licences, LicenceReminderService service, LicenceReminderProperties properties) {
        this.licences = licences;
        this.service = service;
        this.properties = properties;
    }

    @Scheduled(cron = "${meno.party.licence-reminder.cron:0 0 8 * * *}", zone = "Asia/Kolkata")
    void run() {
        if (!properties.enabled()) {
            return;
        }
        for (UUID tenantId : TenantContext.callAsSystem(licences::activeTenantIds)) {
            try {
                TenantContext.callAs(tenantId, null, service::remind);
            } catch (RuntimeException e) {
                log.error("licence reminders failed for tenant {}", tenantId, e);
            }
        }
    }
}
