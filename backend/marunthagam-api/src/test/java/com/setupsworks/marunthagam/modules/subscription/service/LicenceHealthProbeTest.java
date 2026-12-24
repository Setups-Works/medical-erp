package com.setupsworks.marunthagam.modules.subscription.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.platform.api.TenantHealthProbe.HealthCheck;
import com.setupsworks.marunthagam.modules.platform.api.TenantHealthProbe.Status;
import com.setupsworks.marunthagam.modules.platform.api.TenantHealthProbe.Thresholds;
import com.setupsworks.marunthagam.modules.subscription.repository.SubscriptionStore;
import com.setupsworks.marunthagam.modules.subscription.repository.SubscriptionStore.Row;

import org.junit.jupiter.api.Test;

/** The licence rules (PLT-40): far from the end, near the end, ended inside the grace days, ended past them, no plan. */
class LicenceHealthProbeTest {

    // 10:00 UTC is 15:30 on the same day in India, so "today" is 2026-12-22 on both clocks.
    private static final Instant NOW = Instant.parse("2026-12-22T10:00:00Z");
    private static final LocalDate TODAY = LocalDate.of(2026, 12, 22);
    private static final Thresholds T = new Thresholds(24, 72, 24, 72, 7, 30, 36, 72, 5);
    private final SubscriptionStore store = mock(SubscriptionStore.class);
    private final LicenceHealthProbe probe = new LicenceHealthProbe(store);

    private HealthCheck with(LocalDate endsOn, int graceDays, boolean trial) {
        UUID tenant = UUID.randomUUID();
        when(store.find(tenant)).thenReturn(Optional.of(new Row(UUID.randomUUID(), tenant, UUID.randomUUID(), "GROWTH",
                "Growth", "BOTH", null, null, null, null, List.of(), graceDays, trial, endsOn.minusDays(365), endsOn, 0)));
        return probe.check(tenant, NOW, T);
    }

    @Test
    void farFromTheEndIsHealthy() {
        HealthCheck c = with(TODAY.plusDays(31), 7, false);
        assertThat(c.status()).isEqualTo(Status.OK);
        assertThat(c.detail()).contains("31 days left").contains("Growth");
        assertThat(c.fixPath()).isNull();
    }

    @Test
    void withinTheWarnDaysIsAmberWithAFix() {
        HealthCheck c = with(TODAY.plusDays(30), 7, true);
        assertThat(c.status()).isEqualTo(Status.WARNING);
        assertThat(c.detail()).contains("Growth (trial)").contains("30 days left");
        assertThat(c.fixPath()).isEqualTo("/admin/subscription");
        assertThat(c.fixPermission()).isEqualTo("subscription.plan.view");
        assertThat(with(TODAY, 7, false).detail()).contains("today");
        assertThat(with(TODAY.plusDays(1), 7, false).detail()).contains("1 day left");
    }

    @Test
    void endedInsideTheGraceDaysIsRedAndSaysHowManyAreLeft() {
        HealthCheck c = with(TODAY.minusDays(3), 10, false);
        assertThat(c.status()).isEqualTo(Status.CRITICAL);
        assertThat(c.detail()).contains("7 grace days are left");
    }

    @Test
    void endedPastTheGraceDaysSaysSo() {
        HealthCheck c = with(TODAY.minusDays(11), 10, false);
        assertThat(c.status()).isEqualTo(Status.CRITICAL);
        assertThat(c.detail()).contains("The grace days are over");
    }

    @Test
    void noPlanIsAmber() {
        UUID tenant = UUID.randomUUID();
        when(store.find(tenant)).thenReturn(Optional.empty());
        HealthCheck c = probe.check(tenant, NOW, T);
        assertThat(c.status()).isEqualTo(Status.WARNING);
        assertThat(c.detail()).contains("no plan yet");
    }
}
