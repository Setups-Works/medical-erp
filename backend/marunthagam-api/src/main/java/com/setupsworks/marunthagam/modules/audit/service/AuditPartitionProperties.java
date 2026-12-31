package com.setupsworks.marunthagam.modules.audit.service;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * Upkeep of the monthly {@code audit_log} partitions. {@code monthsAhead} is how far ahead months are created
 * (0..36, the database function's own limit); the schedule is {@code meno.audit.partitions.cron} (UTC).
 */
@ConfigurationProperties("meno.audit.partitions")
public record AuditPartitionProperties(
        @DefaultValue("true") boolean enabled,
        @DefaultValue("12") int monthsAhead) {

    public AuditPartitionProperties {
        if (monthsAhead < 0 || monthsAhead > 36) {
            throw new IllegalArgumentException("meno.audit.partitions.months-ahead must be between 0 and 36");
        }
    }
}
