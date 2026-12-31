package com.setupsworks.marunthagam.modules.reporting.service;

import java.util.UUID;

import com.setupsworks.marunthagam.modules.party.api.PaymentReminders;
import com.setupsworks.marunthagam.security.TenantContext;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** Once a day, for every business that has reminder rules (PTY-21). One business failing does not stop the others. */
@Component
class PaymentReminderJob {

    private static final Logger log = LoggerFactory.getLogger(PaymentReminderJob.class);

    private final PaymentReminders reminders;
    private final PaymentReminderRunner runner;

    PaymentReminderJob(PaymentReminders reminders, PaymentReminderRunner runner) {
        this.reminders = reminders;
        this.runner = runner;
    }

    @Scheduled(cron = "${meno.party.payment-reminder.cron:0 30 8 * * *}", zone = "Asia/Kolkata")
    void run() {
        for (UUID tenantId : TenantContext.callAsSystem(reminders::tenantsWithRules)) {
            try {
                TenantContext.callAs(tenantId, null, runner::run);
            } catch (RuntimeException e) {
                log.error("payment reminders failed for tenant {}", tenantId, e);
            }
        }
    }
}
