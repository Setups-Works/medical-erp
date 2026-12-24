package com.setupsworks.marunthagam.modules.assistant.service;

import java.sql.Timestamp;
import java.time.Clock;
import java.time.Duration;

import com.setupsworks.marunthagam.security.TenantContext;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/** AIA-08: redacted messages are deleted after the retention period; the textless question log stays for usage and audit. */
@Component
class AssistantRetentionJob {

    private final JdbcTemplate jdbc;
    private final AssistantProperties properties;
    private final Clock clock;
    private final TransactionTemplate tx;

    AssistantRetentionJob(JdbcTemplate jdbc, AssistantProperties properties, Clock clock, PlatformTransactionManager manager) {
        this.jdbc = jdbc;
        this.properties = properties;
        this.clock = clock;
        this.tx = new TransactionTemplate(manager);
    }

    @Scheduled(cron = "${meno.assistant.retention-cron:0 20 3 * * *}", zone = "Asia/Kolkata")
    void run() {
        TenantContext.runAsSystem(() -> tx.executeWithoutResult(s -> {
            Timestamp before = Timestamp.from(clock.instant().minus(Duration.ofDays(properties.retentionDays())));
            jdbc.update("delete from ai_message where created_at < ?", before);
            jdbc.update("delete from ai_conversation where updated_at < ?", before);
        }));
    }
}
