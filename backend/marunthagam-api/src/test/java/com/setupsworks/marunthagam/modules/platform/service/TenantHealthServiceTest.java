package com.setupsworks.marunthagam.modules.platform.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;

import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.modules.platform.api.TenantHealthProbe;
import com.setupsworks.marunthagam.modules.platform.api.TenantHealthProbe.HealthCheck;
import com.setupsworks.marunthagam.modules.platform.api.TenantHealthProbe.Status;
import com.setupsworks.marunthagam.modules.platform.api.TenantHealthProbe.Thresholds;
import com.setupsworks.marunthagam.modules.platform.service.TenantHealthService.Report;
import com.setupsworks.marunthagam.security.PermissionChecker;
import com.setupsworks.marunthagam.security.TenantContext;

import org.junit.jupiter.api.Test;

/** The aggregator's rules (PLT-40): order, worst status wins, a failing probe is UNKNOWN, fixes follow permissions. */
class TenantHealthServiceTest {

    private static final Instant NOW = Instant.parse("2026-12-22T10:00:00Z");
    private final PermissionChecker permissions = mock(PermissionChecker.class);
    private final HealthProperties properties = new HealthProperties(24, 72, 24, 72, 7, 30, 36, 72, 5);
    private final Clock clock = Clock.fixed(NOW, ZoneOffset.UTC);

    private static TenantHealthProbe probe(String code, HealthCheck result) {
        return new TenantHealthProbe() {
            @Override
            public String code() {
                return code;
            }

            @Override
            public String title() {
                return "Title " + code;
            }

            @Override
            public HealthCheck check(UUID tenantId, Instant now, Thresholds t) {
                if (result == null) {
                    throw new IllegalStateException("select * from secret where value = 'x'");
                }
                return result;
            }
        };
    }

    private static HealthCheck check(String code, Status status, String fixPermission) {
        return new HealthCheck(code, "Title " + code, status, status == Status.OK ? 0 : 1, null, "detail", "hint",
                List.of(), "Open it", "/admin/" + code.toLowerCase(), fixPermission);
    }

    private Report report(TenantHealthProbe... probes) {
        return TenantContext.callAs(UUID.randomUUID(), UUID.randomUUID(),
                () -> new TenantHealthService(List.of(probes), properties, permissions, clock).report());
    }

    @Test
    void answersInTheProbesOrderAndTheWorstStatusIsOverall() {
        when(permissions.has("p")).thenReturn(true);
        Report r = report(probe("A", check("A", Status.OK, null)), probe("B", check("B", Status.WARNING, "p")),
                probe("C", check("C", Status.NOT_APPLICABLE, null)), probe("D", check("D", Status.CRITICAL, "p")));
        assertThat(r.checks()).extracting(TenantHealthService.CheckView::code).containsExactly("A", "B", "C", "D");
        assertThat(r.overall()).isEqualTo(Status.CRITICAL);
        assertThat(r.checkedAt()).isEqualTo(NOW);
    }

    @Test
    void notApplicableAloneIsHealthy() {
        assertThat(report(probe("A", check("A", Status.NOT_APPLICABLE, null))).overall()).isEqualTo(Status.OK);
        assertThat(report().overall()).isEqualTo(Status.OK);
    }

    @Test
    void aWarningOutranksAnUnknownCheck() {
        Report r = report(probe("A", null), probe("B", check("B", Status.WARNING, null)));
        assertThat(r.overall()).isEqualTo(Status.WARNING);
        Report onlyUnknown = report(probe("A", null), probe("B", check("B", Status.OK, null)));
        assertThat(onlyUnknown.overall()).isEqualTo(Status.UNKNOWN);
    }

    @Test
    void aProbeThatThrowsBecomesUnknownAndNeverLeaksItsMessage() {
        Report r = report(probe("A", null), probe("B", check("B", Status.OK, null)));
        TenantHealthService.CheckView a = r.checks().get(0);
        assertThat(a.status()).isEqualTo(Status.UNKNOWN);
        assertThat(a.title()).isEqualTo("Title A");
        assertThat(a.detail()).doesNotContain("secret").doesNotContain("select");
        assertThat(a.fix()).isNull();
        assertThat(r.checks().get(1).status()).isEqualTo(Status.OK);
    }

    @Test
    void aFixIsOfferedOnlyToAPersonWhoMayOpenItsPage() {
        when(permissions.has("may")).thenReturn(true);
        when(permissions.has("may-not")).thenReturn(false);
        Report r = report(probe("A", check("A", Status.WARNING, "may")), probe("B", check("B", Status.WARNING, "may-not")),
                probe("C", check("C", Status.WARNING, null)),
                probe("D", new HealthCheck("D", "Title D", Status.WARNING, 1, null, "d", "h", List.of(), null, null, null)));
        assertThat(r.checks().get(0).fix()).isEqualTo(new TenantHealthService.Fix("Open it", "/admin/a"));
        assertThat(r.checks().get(1).fix()).isNull();
        assertThat(r.checks().get(1).hint()).isEqualTo("hint");
        assertThat(r.checks().get(2).fix()).isNotNull();
        assertThat(r.checks().get(3).fix()).isNull();
    }

    @Test
    void thePageNeedsItsPermission() {
        org.mockito.Mockito.doThrow(new MarunthagamException(org.springframework.http.HttpStatus.FORBIDDEN, "COMMON_PERMISSION_DENIED", "no"))
                .when(permissions).require(TenantHealthService.VIEW);
        assertThatThrownBy(() -> report(probe("A", check("A", Status.OK, null)))).isInstanceOf(MarunthagamException.class);
    }

    @Test
    void ageRulesWarnThenGoCritical() {
        assertThat(Thresholds.byAge(Duration.ofHours(24), 24, 72)).isEqualTo(Status.OK);
        assertThat(Thresholds.byAge(Duration.ofHours(24).plusSeconds(1), 24, 72)).isEqualTo(Status.WARNING);
        assertThat(Thresholds.byAge(Duration.ofHours(72), 24, 72)).isEqualTo(Status.WARNING);
        assertThat(Thresholds.byAge(Duration.ofHours(72).plusSeconds(1), 24, 72)).isEqualTo(Status.CRITICAL);
    }

    @Test
    void thresholdsAreConfigurationWithSaneLimits() {
        assertThat(properties.thresholds().syncWarnHours()).isEqualTo(24);
        assertThatThrownBy(() -> new HealthProperties(0, 72, 24, 72, 7, 30, 36, 72, 5)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new HealthProperties(48, 24, 24, 72, 7, 30, 36, 72, 5)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new HealthProperties(24, 72, 24, 72, 0, 30, 36, 72, 5)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new HealthProperties(24, 72, 24, 72, 7, 0, 36, 72, 5)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new HealthProperties(24, 72, 24, 72, 7, 30, 36, 72, 21)).isInstanceOf(IllegalArgumentException.class);
    }
}
