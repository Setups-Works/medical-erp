package com.setupsworks.marunthagam.modules.platform.service;

import java.time.Clock;
import java.time.Instant;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.platform.api.TenantHealthProbe;
import com.setupsworks.marunthagam.modules.platform.api.TenantHealthProbe.HealthCheck;
import com.setupsworks.marunthagam.modules.platform.api.TenantHealthProbe.Item;
import com.setupsworks.marunthagam.modules.platform.api.TenantHealthProbe.Status;
import com.setupsworks.marunthagam.security.PermissionChecker;
import com.setupsworks.marunthagam.security.TenantContext;

import io.swagger.v3.oas.annotations.media.Schema;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

/**
 * Tenant health (PLT-40): asks every {@link TenantHealthProbe} for its one check and returns them in the probes' own
 * order with the worst status as the overall one. Read only. Needs {@code tenancy.health.view}. A probe that throws
 * becomes an UNKNOWN check (logged without business data), so one broken source never hides the others. A fix button is
 * returned only when the person holds the permission of the page it opens (permissions, never role names).
 */
@Service
public class TenantHealthService {

    public static final String VIEW = "tenancy.health.view";
    private static final Logger LOG = LoggerFactory.getLogger(TenantHealthService.class);

    @Schema(name = "HealthFix")
    public record Fix(String label, String path) {
    }

    @Schema(name = "HealthCheckView")
    public record CheckView(String code, String title, Status status, long count, Instant oldestAt, String detail,
            String hint, List<Item> items, Fix fix) {
    }

    @Schema(name = "TenantHealthReport")
    public record Report(Instant checkedAt, Status overall, List<CheckView> checks) {
    }

    private final List<TenantHealthProbe> probes;
    private final HealthProperties properties;
    private final PermissionChecker permissions;
    private final Clock clock;

    TenantHealthService(List<TenantHealthProbe> probes, HealthProperties properties, PermissionChecker permissions,
            Clock clock) {
        this.probes = probes;
        this.properties = properties;
        this.permissions = permissions;
        this.clock = clock;
    }

    /** Not one transaction: each probe opens its own read-only one, so a failing probe cannot poison the rest. */
    public Report report() {
        permissions.require(VIEW);
        UUID tenantId = TenantContext.requireTenantId();
        Instant now = clock.instant();
        List<CheckView> checks = probes.stream().map(p -> run(p, tenantId, now)).toList();
        Status overall = checks.stream().map(CheckView::status).max(Comparator.comparingInt(TenantHealthService::rank))
                .orElse(Status.OK);
        return new Report(now, rank(overall) == 0 ? Status.OK : overall, checks);
    }

    private CheckView run(TenantHealthProbe probe, UUID tenantId, Instant now) {
        HealthCheck c;
        try {
            c = probe.check(tenantId, now, properties.thresholds());
        } catch (RuntimeException e) {
            // The exception class only: its message may carry SQL or row values.
            LOG.warn("Health probe {} failed: {}", probe.code(), e.getClass().getSimpleName());
            c = HealthCheck.unknown(probe.code(), probe.title());
        }
        boolean canFix = c.fixPath() != null && c.fixLabel() != null
                && (c.fixPermission() == null || permissions.has(c.fixPermission()));
        return new CheckView(c.code(), c.title(), c.status(), c.count(), c.oldestAt(), c.detail(), c.hint(), c.items(),
                canFix ? new Fix(c.fixLabel(), c.fixPath()) : null);
    }

    /** How bad: OK and NOT_APPLICABLE count as nothing. */
    private static int rank(Status s) {
        return switch (s) {
            case OK, NOT_APPLICABLE -> 0;
            case UNKNOWN -> 1;
            case WARNING -> 2;
            case CRITICAL -> 3;
        };
    }
}
