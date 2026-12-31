package com.setupsworks.marunthagam.modules.platform.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.platform.repository.AnalyticsStore.Health;
import com.setupsworks.marunthagam.modules.platform.repository.AnalyticsStore.Tenant;
import com.setupsworks.marunthagam.modules.platform.service.PlatformAnalyticsService.Analytics;

import org.junit.jupiter.api.Test;

/** The rules of the platform analytics (DSH-09) without a database. Synthetic businesses only. */
class PlatformAnalyticsServiceTest {

    private static final LocalDate TODAY = LocalDate.of(2026, 12, 21);
    private static final AnalyticsProperties PROPS = new AnalyticsProperties(30, 7, 7, 80, 2);
    private static final Health QUIET = new Health(0, 0, 0);

    private static Tenant t(String name, String status, int ageDays, String plan, boolean trial, LocalDate ends,
            String price, int months, int invoices, int maxInvoices, long steps) {
        return new Tenant(UUID.randomUUID(), name, name.toLowerCase(), status,
                TODAY.minusDays(ageDays).atStartOfDay().toInstant(java.time.ZoneOffset.UTC), plan,
                plan == null ? null : plan + " plan", trial, ends, price == null ? null : new BigDecimal(price), months,
                "INR", maxInvoices == 0 ? null : maxInvoices, null, null, null, 1, invoices, 2, 3, 1, steps);
    }

    @Test
    void countsPlansTrialsAndNoPlan() {
        Analytics a = PlatformAnalyticsService.compute(List.of(
                t("A", "ACTIVE", 100, "GROWTH", false, TODAY.plusDays(200), "12000", 12, 10, 0, 6),
                t("B", "ACTIVE", 20, "STARTER", true, TODAY.plusDays(5), "0", 1, 0, 0, 6),
                t("C", "ACTIVE", 1, null, false, null, null, 0, 0, 0, 0)), QUIET, 6, TODAY, PROPS);
        assertThat(a.businesses()).isEqualTo(3);
        assertThat(a.paid()).isEqualTo(1);
        assertThat(a.trials()).isEqualTo(1);
        assertThat(a.noPlan()).isEqualTo(1);
        assertThat(a.plans()).extracting(PlatformAnalyticsService.PlanShare::code).containsExactlyInAnyOrder("GROWTH", "STARTER");
        assertThat(a.health().trialsEnding()).isEqualTo(1);
    }

    @Test
    void revenueIsAnEstimateFromListPricePerMonthForPaidPlansNotEndedAndNeverTrials() {
        Analytics a = PlatformAnalyticsService.compute(List.of(
                t("A", "ACTIVE", 100, "GROWTH", false, TODAY.plusDays(200), "12000", 12, 0, 0, 6),
                t("B", "ACTIVE", 100, "GROWTH", false, TODAY.plusDays(10), "12000", 12, 0, 0, 6),
                t("ENDED", "ACTIVE", 100, "GROWTH", false, TODAY.minusDays(1), "12000", 12, 0, 0, 6),
                t("TRIAL", "ACTIVE", 100, "GROWTH", true, TODAY.plusDays(60), "12000", 12, 0, 0, 6)), QUIET, 6, TODAY, PROPS);
        assertThat(a.revenue()).hasSize(1);
        assertThat(a.revenue().get(0).monthly()).isEqualTo("2000.00");
        assertThat(a.revenue().get(0).yearly()).isEqualTo("24000.00");
        assertThat(a.revenue().get(0).payingBusinesses()).isEqualTo(2);
        assertThat(a.health().expired()).isEqualTo(1);
        assertThat(a.health().expiringSoon()).isEqualTo(1);
    }

    @Test
    void healthCountsSuspendedStuckAndNearLimitAndUsageRanksBusinesses() {
        Analytics a = PlatformAnalyticsService.compute(List.of(
                t("Busy", "ACTIVE", 100, "GROWTH", false, TODAY.plusDays(200), "1200", 12, 85, 100, 6),
                t("Quiet", "SUSPENDED", 100, "GROWTH", false, TODAY.plusDays(200), "1200", 12, 5, 100, 6),
                t("Stuck", "ACTIVE", 30, null, false, null, null, 0, 0, 0, 2),
                t("New", "ACTIVE", 2, null, false, null, null, 0, 0, 0, 0)), new Health(2, 1, 3), 6, TODAY, PROPS);
        assertThat(a.health().suspended()).isEqualTo(1);
        assertThat(a.health().stuckInSetUp()).isEqualTo(1);
        assertThat(a.health().openSecurityAlerts()).isEqualTo(2);
        assertThat(a.health().openIncidents()).isEqualTo(1);
        assertThat(a.health().overdueFindings()).isEqualTo(3);
        assertThat(a.usage().nearLimit()).isEqualTo(1);
        assertThat(a.usage().invoicesMonth()).isEqualTo(90);
        assertThat(a.usage().top()).extracting(PlatformAnalyticsService.TopBusiness::name).containsExactly("Busy", "Quiet");
    }

    @Test
    void anEmptyPlatformHasNoFiguresAndNoRevenue() {
        Analytics a = PlatformAnalyticsService.compute(List.of(), QUIET, 6, TODAY, PROPS);
        assertThat(a.businesses()).isZero();
        assertThat(a.revenue()).isEmpty();
        assertThat(a.usage().top()).isEmpty();
        assertThat(Instant.EPOCH).isNotNull();
    }
}
