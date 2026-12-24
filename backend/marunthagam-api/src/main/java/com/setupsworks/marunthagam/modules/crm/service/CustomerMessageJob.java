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

/** Once a morning, for the businesses that switched automatic messages on. */
@Component
class CustomerMessageJob {

    private static final Logger log = LoggerFactory.getLogger(CustomerMessageJob.class);

    private final JdbcTemplate jdbc;
    private final RefillService refills;
    private final GreetingService greetings;
    private final MessageSettingService settings;
    private final TransactionTemplate tx;

    CustomerMessageJob(JdbcTemplate jdbc, RefillService refills, GreetingService greetings,
            MessageSettingService settings, PlatformTransactionManager manager) {
        this.jdbc = jdbc;
        this.refills = refills;
        this.greetings = greetings;
        this.settings = settings;
        this.tx = new TransactionTemplate(manager);
    }

    @Scheduled(cron = "${meno.crm.messages.cron:0 30 10 * * *}", zone = "Asia/Kolkata")
    void run() {
        List<UUID> tenants = TenantContext.callAsSystem(() -> tx.execute(s -> jdbc.queryForList(
                "select tenant_id from crm_message_setting where refill_auto or greeting_auto", UUID.class)));
        for (UUID tenantId : tenants) {
            try {
                TenantContext.callAs(tenantId, null, () -> tx.execute(s -> {
                    send(tenantId);
                    return null;
                }));
            } catch (RuntimeException e) {
                log.error("customer messages failed for tenant {}", tenantId, e);
            }
        }
    }

    private void send(UUID tenantId) {
        if (settings.read(tenantId).refillAuto()) {
            refills.sendDue(tenantId);
        }
        if (settings.read(tenantId).greetingAuto()) {
            greetings.sendToday(tenantId);
        }
    }
}
