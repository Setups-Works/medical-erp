package com.setupsworks.marunthagam.modules.tenancy.service;

import java.time.Clock;
import java.time.Instant;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.setupsworks.marunthagam.modules.tenancy.api.DataHealthCheck;
import com.setupsworks.marunthagam.security.PermissionChecker;
import com.setupsworks.marunthagam.security.TenantContext;

/** Runs every data health check for the signed-in business (ADM-14). Nothing is changed. */
@Service
public class DataHealthService {

    public static final String VIEW = "audit.datahealth.view";

    @io.swagger.v3.oas.annotations.media.Schema(name = "DataHealthCheckResult")
    public record CheckResult(String code, String title, long total, List<DataHealthCheck.Finding> findings) {
    }

    @io.swagger.v3.oas.annotations.media.Schema(name = "DataHealthReport")
    public record Report(Instant checkedAt, List<CheckResult> checks) {
    }

    private final List<DataHealthCheck> checks;
    private final PermissionChecker permissions;
    private final Clock clock;
    private final int maxRows;

    DataHealthService(List<DataHealthCheck> checks, PermissionChecker permissions, Clock clock,
            @Value("${meno.data-health.max-rows:50}") int maxRows) {
        this.checks = checks.stream().sorted(Comparator.comparingInt(DataHealthCheck::order)).toList();
        this.permissions = permissions;
        this.clock = clock;
        this.maxRows = maxRows;
    }

    @Transactional(readOnly = true)
    public Report run() {
        permissions.require(VIEW);
        UUID tenantId = TenantContext.requireTenantId();
        return new Report(clock.instant(), checks.stream().map(c -> {
            DataHealthCheck.Found found = c.run(tenantId, maxRows);
            return new CheckResult(c.code(), c.title(), found.total(), found.rows());
        }).toList());
    }
}
