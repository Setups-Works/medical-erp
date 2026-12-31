package com.setupsworks.marunthagam.modules.subscription.service;

import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.Locale;
import java.util.UUID;

import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.security.TenantContext;

import io.swagger.v3.oas.annotations.media.Schema;

/** The license state everyone signed in may read, and what restricted mode refuses (LIC-05, LIC-06). */
@Service
public class LicenseStatusService {

    private static final ZoneId INDIA = ZoneId.of("Asia/Kolkata");

    @Schema(name = "LicenseStatus")
    public record Status(String state, Long daysLeft, boolean restricted, boolean renewalAllowed) {
    }

    record Plan(LocalDate endsOn, int graceDays, String edition) {
    }

    private final JdbcTemplate jdbc;
    private final EnforcementProperties enforcement;
    private final LicenseProperties license;
    private final Clock clock;

    LicenseStatusService(JdbcTemplate jdbc, EnforcementProperties enforcement, LicenseProperties license,
            Clock clock) {
        this.jdbc = jdbc;
        this.enforcement = enforcement;
        this.license = license;
        this.clock = clock;
    }

    Plan plan(UUID tenantId) {
        return jdbc.query("select ends_on, grace_days, edition from tenant_subscription where tenant_id = ?",
                (rs, i) -> new Plan(rs.getObject("ends_on", LocalDate.class), rs.getInt("grace_days"),
                        rs.getString("edition")), tenantId).stream().findFirst().orElse(null);
    }

    @Transactional(readOnly = true)
    public Status status() {
        Plan plan = plan(TenantContext.requireTenantId());
        LocalDate today = LocalDate.now(clock.withZone(INDIA));
        LocalDate end = plan == null ? null : plan.endsOn();
        var state = LicenseLifecycle.state(end, plan == null ? 0 : plan.graceDays(), today,
                license.expiringDays());
        return new Status(state.name(), end == null ? null : ChronoUnit.DAYS.between(today, end),
                enforcement.enabled() && state == LicenseLifecycle.State.EXPIRED, license.renewalEnabled());
    }

    /** Called before anything new is created. Reading, reports, export, payments received and sync are never refused. */
    @Transactional(readOnly = true)
    public void requireAllowed(String path) {
        if (!enforcement.enabled() || TenantContext.tenantId().isEmpty()) {
            return;
        }
        if (matches(enforcement.blockedPaths(), path) && !matches(enforcement.allowedPaths(), path)) {
            requireWritableOn(today());
        }
        if (matches(enforcement.wholesalePaths(), path)) {
            requireEdition("WHOLESALE");
        }
        enforcement.featurePaths().forEach((feature, paths) -> {
            if (matches(paths, path)) {
                requireFeature(feature);
            }
        });
    }

    /** LIC-06: a document made on {@code madeOn} is allowed up to the last grace day, even if it arrives later. */
    @Transactional(readOnly = true)
    public void requireWritableOn(LocalDate madeOn) {
        Plan plan = enforced();
        if (plan != null && LicenseLifecycle.state(plan.endsOn(), plan.graceDays(), madeOn,
                license.expiringDays()) == LicenseLifecycle.State.EXPIRED) {
            throw new MarunthagamException(HttpStatus.FORBIDDEN, "SUBSCRIPTION_LICENSE_EXPIRED",
                    "Your license has ended, so new records can't be added. Renew to continue.");
        }
    }

    @Transactional(readOnly = true)
    public void requireEdition(String edition) {
        Plan plan = enforced();
        if (plan != null && !"BOTH".equals(plan.edition()) && !edition.equals(plan.edition())) {
            throw new MarunthagamException(HttpStatus.FORBIDDEN, "SUBSCRIPTION_LICENSE_EDITION",
                    "Your plan does not include " + edition.toLowerCase(Locale.ROOT) + ".");
        }
    }

    @Transactional(readOnly = true)
    public void requireFeature(String feature) {
        Plan plan = enforced();
        if (plan == null) {
            return;
        }
        Boolean has = jdbc.queryForObject(
                "select ? = any(features) from tenant_subscription where tenant_id = ?", Boolean.class, feature,
                TenantContext.requireTenantId());
        if (!Boolean.TRUE.equals(has)) {
            throw new MarunthagamException(HttpStatus.FORBIDDEN, "SUBSCRIPTION_LICENSE_FEATURE",
                    "Your plan does not include this feature.");
        }
    }

    /** The plan to check against, or null when nothing is refused (switch off, no tenant, no plan). */
    private Plan enforced() {
        return enforcement.enabled() ? TenantContext.tenantId().map(this::plan).orElse(null) : null;
    }

    private LocalDate today() {
        return LocalDate.now(clock.withZone(INDIA));
    }

    private static boolean matches(java.util.List<String> prefixes, String path) {
        return prefixes.stream().anyMatch(p -> path.equals(p) || path.startsWith(p + "/"));
    }
}
