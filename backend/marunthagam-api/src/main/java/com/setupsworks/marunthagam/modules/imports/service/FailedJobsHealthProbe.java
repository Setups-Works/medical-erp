package com.setupsworks.marunthagam.modules.imports.service;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.imports.repository.ImportHealthStore;
import com.setupsworks.marunthagam.modules.imports.repository.ImportHealthStore.Failed;
import com.setupsworks.marunthagam.modules.platform.api.TenantHealthProbe;

import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Failed jobs (PLT-40): import jobs that ended FAILED in the last few days and were not run again to the end. Amber
 * while any is left; the person can re-run a job from the Import centre, which is the fix.
 */
@Component
@Order(20)
class FailedJobsHealthProbe implements TenantHealthProbe {

    static final String CODE = "FAILED_JOBS";
    static final String TITLE = "Failed jobs";

    private final ImportHealthStore store;

    FailedJobsHealthProbe(ImportHealthStore store) {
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
        Instant since = now.minus(Duration.ofDays(t.jobWindowDays()));
        long failed = store.countFailedSince(tenantId, since);
        if (failed == 0) {
            return HealthCheck.ok(CODE, TITLE, "No import failed in the last " + t.jobWindowDays() + " days.");
        }
        List<Failed> rows = store.failedSince(tenantId, since, t.maxItems());
        List<Item> items = rows.stream().map(f -> new Item(f.fileName(), f.failedAt(), f.message())).toList();
        return new HealthCheck(CODE, TITLE, Status.WARNING, failed, rows.isEmpty() ? null : rows.get(0).failedAt(),
                failed + (failed == 1 ? " import" : " imports") + " failed in the last " + t.jobWindowDays()
                        + " days and " + (failed == 1 ? "was" : "were") + " not run again.",
                "Open the import, read why it stopped, fix the file and run it again.", items, "Open the Import centre",
                "/admin/imports", ImportJobService.VIEW);
    }
}
