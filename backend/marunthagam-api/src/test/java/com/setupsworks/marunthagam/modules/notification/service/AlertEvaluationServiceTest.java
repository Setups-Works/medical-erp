package com.setupsworks.marunthagam.modules.notification.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.notification.api.AlertRules;
import com.setupsworks.marunthagam.modules.notification.api.AlertSource;
import com.setupsworks.marunthagam.modules.notification.api.AlertSource.Finding;
import com.setupsworks.marunthagam.modules.notification.api.InAppNotifier;
import com.setupsworks.marunthagam.modules.notification.api.InAppNotifier.Notice;
import com.setupsworks.marunthagam.modules.notification.api.InAppNotifier.Severity;
import com.setupsworks.marunthagam.modules.notification.repository.AlertDeliveryStore;

import org.junit.jupiter.api.Test;
import org.springframework.transaction.PlatformTransactionManager;

/** The evaluator's own rules (NTF-05): rule off, claim before notify, nobody to tell, per-run cap, one source failing. */
class AlertEvaluationServiceTest {

    private static final UUID TENANT = UUID.randomUUID();
    private static final UUID A = UUID.randomUUID();
    private static final UUID B = UUID.randomUUID();
    private static final Notice NOTICE = new Notice("LOW_STOCK", Severity.INFO, "T", null, null);

    private final AlertRules rules = mock(AlertRules.class);
    private final AlertDeliveryStore deliveries = mock(AlertDeliveryStore.class);
    private final InAppNotifier notifier = mock(InAppNotifier.class);
    private final Clock clock = Clock.fixed(Instant.parse("2026-12-18T06:00:00Z"), ZoneOffset.UTC);

    private AlertEvaluationService service(int cap, AlertSource... sources) {
        return new AlertEvaluationService(List.of(sources), rules, deliveries, notifier,
                new AlertEvaluationProperties(true, cap), mock(PlatformTransactionManager.class), clock);
    }

    private static AlertSource source(String code, List<Finding> findings) {
        AlertSource s = mock(AlertSource.class);
        when(s.code()).thenReturn(code);
        when(s.scan(any(), any(), any(), any())).thenReturn(findings);
        return s;
    }

    @Test
    void aSwitchedOffRuleIsNeverScanned() {
        AlertSource s = source("LOW_STOCK", List.of());
        when(rules.effective(TENANT, "LOW_STOCK")).thenReturn(new AlertRules.Rule(false, null));
        assertThat(service(10, s).evaluate(TENANT)).isZero();
        verify(s, never()).scan(any(), any(), any(), any());
    }

    @Test
    void theThresholdAndTheDayAreHandedToTheSourceInTheIndianCalendar() {
        AlertSource s = source("NEAR_EXPIRY", List.of());
        when(rules.effective(TENANT, "NEAR_EXPIRY")).thenReturn(new AlertRules.Rule(true, 45));
        service(10, s).evaluate(TENANT);
        verify(s).scan(eq(TENANT), eq(45), eq(java.time.LocalDate.of(2026, 12, 18)), eq(clock.instant()));
    }

    @Test
    void aFindingAlreadyDeliveredIsSkippedAndOneWithNobodyToTellIsNotClaimed() {
        Finding done = new Finding("k1", List.of(A), NOTICE);
        Finding fresh = new Finding("k2", List.of(A, B), NOTICE);
        Finding nobody = new Finding("k3", List.of(), NOTICE);
        AlertSource s = source("LOW_STOCK", List.of(done, fresh, nobody));
        when(rules.effective(TENANT, "LOW_STOCK")).thenReturn(new AlertRules.Rule(true, null));
        when(deliveries.claim(eq(TENANT), eq("LOW_STOCK"), eq("k1"), any())).thenReturn(false);
        when(deliveries.claim(eq(TENANT), eq("LOW_STOCK"), eq("k2"), any())).thenReturn(true);

        assertThat(service(10, s).evaluate(TENANT)).isEqualTo(1);

        verify(notifier).notify(A, NOTICE);
        verify(notifier).notify(B, NOTICE);
        verify(deliveries, never()).claim(eq(TENANT), eq("LOW_STOCK"), eq("k3"), any());
    }

    @Test
    void theCapStopsNewNoticesButSkippedOnesDoNotCountTowardsIt() {
        List<Finding> five = List.of(new Finding("a", List.of(A), NOTICE), new Finding("b", List.of(A), NOTICE),
                new Finding("c", List.of(A), NOTICE), new Finding("d", List.of(A), NOTICE),
                new Finding("e", List.of(A), NOTICE));
        AlertSource s = source("LOW_STOCK", five);
        when(rules.effective(TENANT, "LOW_STOCK")).thenReturn(new AlertRules.Rule(true, null));
        when(deliveries.claim(any(), any(), eq("a"), any())).thenReturn(false);
        when(deliveries.claim(any(), any(), eq("b"), any())).thenReturn(true);
        when(deliveries.claim(any(), any(), eq("c"), any())).thenReturn(true);
        when(deliveries.claim(any(), any(), eq("d"), any())).thenReturn(true);

        assertThat(service(2, s).evaluate(TENANT)).isEqualTo(2);

        verify(notifier, times(2)).notify(eq(A), any());
        verify(deliveries, never()).claim(any(), any(), eq("d"), any());
    }

    @Test
    void oneSourceFailingDoesNotStopTheOthers() {
        AlertSource broken = mock(AlertSource.class);
        when(broken.code()).thenReturn("NEAR_EXPIRY");
        when(rules.effective(TENANT, "NEAR_EXPIRY")).thenThrow(new IllegalStateException("boom"));
        AlertSource ok = source("LOW_STOCK", List.of(new Finding("k", List.of(A), NOTICE)));
        when(rules.effective(TENANT, "LOW_STOCK")).thenReturn(new AlertRules.Rule(true, null));
        when(deliveries.claim(any(), any(), any(), any())).thenReturn(true);

        assertThat(service(10, broken, ok).evaluate(TENANT)).isEqualTo(1);
    }
}
