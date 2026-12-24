package com.setupsworks.marunthagam.modules.platform.service;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.platform.api.TenantHealthProbe;
import com.setupsworks.marunthagam.modules.platform.repository.BackupRunStore;
import com.setupsworks.marunthagam.modules.platform.repository.BackupRunStore.Run;

import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Backup state (PLT-40): the age of the last good backup of the database and whether the newest run failed. Backups
 * belong to the whole platform, so every business sees the same answer; the fix is with Marunthagam, not a page of the
 * business. Amber past the warn age, red past the critical age or when the newest run failed after the last good one.
 */
@Component
@Order(60)
class BackupHealthProbe implements TenantHealthProbe {

    static final String CODE = "BACKUP";
    static final String TITLE = "Backups";
    private static final String HINT = "Marunthagam runs the backups. If this stays amber or red, tell Marunthagam support.";

    private final BackupRunStore store;

    BackupHealthProbe(BackupRunStore store) {
        this.store = store;
    }

    @Override
    public String code() {
        return CODE;
    }

    @Override
    public String title() {
        return TITLE;
    }

    @Override
    @Transactional(readOnly = true)
    public HealthCheck check(UUID tenantId, Instant now, Thresholds t) {
        List<Run> recent = store.latest(Math.min(t.maxItems(), 3));
        if (recent.isEmpty()) {
            return new HealthCheck(CODE, TITLE, Status.WARNING, 0, null, "No backup has been recorded yet.", HINT,
                    List.of(), null, null, null);
        }
        Run good = store.latestSucceeded();
        List<Item> items = recent.stream().map(r -> new Item(
                "SUCCEEDED".equals(r.status()) ? "Backup finished" : "Backup failed", r.finishedAt(),
                "SUCCEEDED".equals(r.status()) ? (r.uploaded() ? "Copied off the server" : "Kept on the server only")
                        : r.message())).toList();
        if (good == null) {
            return new HealthCheck(CODE, TITLE, Status.CRITICAL, 1, recent.get(recent.size() - 1).finishedAt(),
                    "No backup has finished successfully.", HINT, items, null, null, null);
        }
        boolean newestFailed = !"SUCCEEDED".equals(recent.get(0).status());
        Status byAge = Thresholds.byAge(Duration.between(good.finishedAt(), now), t.backupWarnHours(),
                t.backupCriticalHours());
        Status status = newestFailed ? Status.CRITICAL : byAge;
        if (status == Status.OK) {
            return new HealthCheck(CODE, TITLE, Status.OK, 0, null,
                    "The last backup finished " + ago(good.finishedAt(), now) + ".", null, items, null, null, null);
        }
        String detail = newestFailed ? "The newest backup failed. The last good one finished " + ago(good.finishedAt(), now) + "."
                : "The last good backup finished " + ago(good.finishedAt(), now) + ".";
        return new HealthCheck(CODE, TITLE, status, 1, good.finishedAt(), detail, HINT, items, null, null, null);
    }

    /** "5 hours ago" / "3 days ago": whole units, never a clock time (the page shows the exact time beside it). */
    static String ago(Instant then, Instant now) {
        long hours = Math.max(0, Duration.between(then, now).toHours());
        if (hours < 1) {
            return "less than an hour ago";
        }
        if (hours < 48) {
            return hours + (hours == 1 ? " hour ago" : " hours ago");
        }
        return hours / 24 + " days ago";
    }
}
