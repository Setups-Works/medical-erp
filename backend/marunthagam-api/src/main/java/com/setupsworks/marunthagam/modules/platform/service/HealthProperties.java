package com.setupsworks.marunthagam.modules.platform.service;

import com.setupsworks.marunthagam.modules.platform.api.TenantHealthProbe.Thresholds;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * How late is late on the tenant health page (PLT-40). These are the builder's operating choices (not tax or pharmacy
 * law), so they are configuration and change without a release. The numbers suit a daily sync and a daily backup.
 *
 * @param syncWarnHours      a device that has not synced for longer than this is amber (24)
 * @param syncCriticalHours  ... and red after this (72)
 * @param queueWarnHours     an e-invoice or e-way bill waiting longer than this is amber (24)
 * @param queueCriticalHours ... and red after this (72)
 * @param jobWindowDays      failed jobs are counted this many days back (7)
 * @param licenceWarnDays    amber when the plan ends within this many days (30)
 * @param backupWarnHours    amber when the last good backup is older than this (36)
 * @param backupCriticalHours red when it is older than this (72)
 * @param maxItems           rows listed under a check (5)
 */
@ConfigurationProperties("meno.platform.health")
public record HealthProperties(
        @DefaultValue("24") int syncWarnHours,
        @DefaultValue("72") int syncCriticalHours,
        @DefaultValue("24") int queueWarnHours,
        @DefaultValue("72") int queueCriticalHours,
        @DefaultValue("7") int jobWindowDays,
        @DefaultValue("30") int licenceWarnDays,
        @DefaultValue("36") int backupWarnHours,
        @DefaultValue("72") int backupCriticalHours,
        @DefaultValue("5") int maxItems) {

    public HealthProperties {
        pair("sync", syncWarnHours, syncCriticalHours);
        pair("queue", queueWarnHours, queueCriticalHours);
        pair("backup", backupWarnHours, backupCriticalHours);
        if (jobWindowDays < 1 || jobWindowDays > 90) {
            throw new IllegalArgumentException("meno.platform.health.job-window-days must be 1 to 90");
        }
        if (licenceWarnDays < 1 || licenceWarnDays > 365) {
            throw new IllegalArgumentException("meno.platform.health.licence-warn-days must be 1 to 365");
        }
        if (maxItems < 1 || maxItems > 20) {
            throw new IllegalArgumentException("meno.platform.health.max-items must be 1 to 20");
        }
    }

    private static void pair(String name, int warn, int critical) {
        if (warn < 1 || critical < warn || critical > 8760) {
            throw new IllegalArgumentException(
                    "meno.platform.health." + name + "-warn-hours must be at least 1 and no more than the critical limit");
        }
    }

    public Thresholds thresholds() {
        return new Thresholds(syncWarnHours, syncCriticalHours, queueWarnHours, queueCriticalHours, jobWindowDays,
                licenceWarnDays, backupWarnHours, backupCriticalHours, maxItems);
    }
}
