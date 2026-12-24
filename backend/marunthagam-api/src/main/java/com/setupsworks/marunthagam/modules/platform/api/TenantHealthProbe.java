package com.setupsworks.marunthagam.modules.platform.api;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

/**
 * One thing the tenant health page watches (PLT-40), implemented by the module that owns the data: devices by
 * {@code sync}, failed jobs by {@code imports}, the e-invoice and e-way queues by {@code sales}, the plan by
 * {@code subscription}, backups by {@code platform}. A probe only reads, as the business being looked at (the tenant
 * comes from {@code TenantContext}; {@code tenantId} is passed so every statement names it). It answers with exactly one
 * {@link HealthCheck}; a probe that throws is shown as UNKNOWN and never takes the page down.
 */
public interface TenantHealthProbe {

    /** Stable code of the check, e.g. DEVICE_SYNC. Used by the screen and by tests. */
    String code();

    /** The name the page shows for the check, used when the probe itself failed. */
    String title();

    HealthCheck check(UUID tenantId, Instant now, Thresholds thresholds);

    /** How late is late. Configuration ({@code meno.platform.health.*}), never a constant in a probe. */
    record Thresholds(int syncWarnHours, int syncCriticalHours, int queueWarnHours, int queueCriticalHours,
            int jobWindowDays, int licenceWarnDays, int backupWarnHours, int backupCriticalHours, int maxItems) {

        /** WARNING once {@code age} passes the warn limit, CRITICAL once it passes the critical limit. */
        public static Status byAge(Duration age, int warnHours, int criticalHours) {
            if (age.compareTo(Duration.ofHours(criticalHours)) > 0) {
                return Status.CRITICAL;
            }
            return age.compareTo(Duration.ofHours(warnHours)) > 0 ? Status.WARNING : Status.OK;
        }
    }

    enum Status {
        /** Nothing to do. */
        OK,
        /** Needs attention soon. */
        WARNING,
        /** Needs attention now. */
        CRITICAL,
        /** The business does not use this (e.g. e-invoicing is off, no devices yet). */
        NOT_APPLICABLE,
        /** The check itself could not run. */
        UNKNOWN
    }

    /** A row behind a number: a device, a failed import, an invoice. {@code since} and {@code note} may be null. */
    @Schema(name = "HealthItem")
    record Item(String label, Instant since, String note) {
    }

    /**
     * @param count      how many things are wrong (0 when OK)
     * @param oldestAt   when the oldest of them started waiting or failing; null when none
     * @param detail     one friendly sentence saying what the numbers mean
     * @param hint       what to do about it, in a sentence (shown when the person cannot open the fixing page)
     * @param items      the worst few, oldest first, at most {@code Thresholds.maxItems}
     * @param fixLabel   the button text of the fix, e.g. "Open Devices"; null when the fix is not on a page
     * @param fixPath    the app route that fixes it; null when there is none
     * @param fixPermission the permission needed to open {@code fixPath}; the page hides the button without it
     */
    record HealthCheck(String code, String title, Status status, long count, Instant oldestAt, String detail,
            String hint, List<Item> items, String fixLabel, String fixPath, String fixPermission) {

        public HealthCheck {
            items = items == null ? List.of() : List.copyOf(items);
        }

        public static HealthCheck ok(String code, String title, String detail) {
            return new HealthCheck(code, title, Status.OK, 0, null, detail, null, List.of(), null, null, null);
        }

        public static HealthCheck notApplicable(String code, String title, String detail) {
            return new HealthCheck(code, title, Status.NOT_APPLICABLE, 0, null, detail, null, List.of(), null, null,
                    null);
        }

        public static HealthCheck unknown(String code, String title) {
            return new HealthCheck(code, title, Status.UNKNOWN, 0, null, "We couldn't check this just now.",
                    "Refresh in a minute. If it keeps failing, tell Marunthagam support.", List.of(), null, null, null);
        }
    }
}
