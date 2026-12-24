package com.setupsworks.marunthagam.modules.crm.service;

import java.util.List;
import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import com.setupsworks.marunthagam.security.TenantContext;

/** NTF-06: every few minutes, sends the dose reminders that are due, for businesses that switched them on. */
@Component
class DoseReminderJob {

    private static final Logger log = LoggerFactory.getLogger(DoseReminderJob.class);

    private final JdbcTemplate jdbc;
    private final DoseReminderService reminders;
    private final TransactionTemplate tx;

    DoseReminderJob(JdbcTemplate jdbc, DoseReminderService reminders, PlatformTransactionManager manager) {
        this.jdbc = jdbc;
        this.reminders = reminders;
        this.tx = new TransactionTemplate(manager);
    }

    @Scheduled(cron = "${meno.crm.dose.cron:0 */10 * * * *}", zone = "Asia/Kolkata")
    void run() {
        List<UUID> tenants = TenantContext.callAsSystem(() -> tx.execute(s -> jdbc.queryForList("select tenant_id from crm_dose_setting where enabled", UUID.class)));
        for (UUID tenantId : tenants) {
            try {
                TenantContext.callAs(tenantId, null, () -> tx.execute(s -> reminders.sendDue(tenantId)));
            } catch (RuntimeException e) {
                // Never log who or what: a tenant id and the cause only.
                log.error("dose reminders failed for tenant {}", tenantId, e);
            }
        }
    }
}
