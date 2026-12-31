package com.setupsworks.marunthagam.modules.inventory.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Map;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.audit.api.AuditAction;
import com.setupsworks.marunthagam.modules.audit.api.AuditEntity;
import com.setupsworks.marunthagam.modules.audit.api.AuditEvent;
import com.setupsworks.marunthagam.modules.audit.api.AuditPeople;
import com.setupsworks.marunthagam.modules.audit.api.AuditRecorder;
import com.setupsworks.marunthagam.modules.inventory.api.StockReconciliationFailed;
import com.setupsworks.marunthagam.modules.inventory.repository.ReconciliationStore;
import com.setupsworks.marunthagam.modules.inventory.repository.ReconciliationStore.Counts;
import com.setupsworks.marunthagam.modules.inventory.repository.StockStore;
import com.setupsworks.marunthagam.security.PermissionChecker;
import com.setupsworks.marunthagam.security.TenantContext;

import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.context.ApplicationEventPublisher;

/** Reconciliation runs without a database: permissions, what is recorded, audit, the event, the advisory lock. */
class ReconciliationServiceTest {

    private static final Clock CLOCK = Clock.fixed(Instant.parse("2026-12-04T06:00:00Z"), ZoneOffset.UTC);

    private final ReconciliationStore store = mock(ReconciliationStore.class);
    private final StockStore stock = mock(StockStore.class);
    private final PermissionChecker permissions = mock(PermissionChecker.class);
    private final AuditRecorder audit = mock(AuditRecorder.class);
    private final AuditPeople people = mock(AuditPeople.class);
    private final ApplicationEventPublisher events = mock(ApplicationEventPublisher.class);
    private final ReconciliationService service = new ReconciliationService(store, stock, permissions, audit, people,
            events, CLOCK);
    private final UUID tenant = UUID.randomUUID();
    private final UUID user = UUID.randomUUID();
    private final UUID runId = UUID.randomUUID();

    private void givenCounts(long checked, long drift) {
        when(store.counts(tenant, null)).thenReturn(new Counts(checked, drift));
        when(store.newRunId()).thenReturn(runId);
        when(people.names(tenant)).thenReturn(Map.of(user, "Ravi Kumar"));
    }

    @Test
    void aManualRunChecksThePermissionRecordsTheCountsAndAudits() {
        givenCounts(10, 2);

        var run = TenantContext.callAs(tenant, user, service::runNow);

        verify(permissions).require("inventory.reconciliation.run");
        assertThat(run.trigger()).isEqualTo("MANUAL");
        assertThat(run.status()).isEqualTo("DRIFT");
        assertThat(run.batchesChecked()).isEqualTo(10);
        assertThat(run.driftCount()).isEqualTo(2);
        assertThat(run.requestedBy()).isEqualTo(user);
        assertThat(run.requestedByName()).isEqualTo("Ravi Kumar");
        verify(store).insertRun(eq(tenant), eq(runId), eq("MANUAL"), eq("DRIFT"), eq(new Counts(10, 2)), any(), any(),
                eq(user));
        ArgumentCaptor<AuditEvent> e = ArgumentCaptor.forClass(AuditEvent.class);
        verify(audit).record(e.capture());
        assertThat(e.getValue().action()).isEqualTo(AuditAction.CREATE);
        assertThat(e.getValue().entityType()).isEqualTo(AuditEntity.STOCK_RECONCILIATION);
        verify(events, never()).publishEvent(any(Object.class)); // a person is looking at the result: no alert event
    }

    @Test
    void aCleanManualRunIsClean() {
        givenCounts(4, 0);
        var run = TenantContext.callAs(tenant, user, service::runNow);
        assertThat(run.status()).isEqualTo("CLEAN");
    }

    @Test
    void aScheduledRunWithDriftPublishesTheFailedEventWithCountsOnly() {
        givenCounts(10, 3);
        when(store.tryRunLock(tenant)).thenReturn(true);

        var run = TenantContext.callAs(tenant, null, service::runScheduled);

        assertThat(run).isPresent();
        assertThat(run.get().trigger()).isEqualTo("SCHEDULED");
        assertThat(run.get().requestedBy()).isNull();
        ArgumentCaptor<Object> ev = ArgumentCaptor.forClass(Object.class);
        verify(events).publishEvent(ev.capture());
        assertThat(ev.getValue()).isInstanceOfSatisfying(StockReconciliationFailed.class, f -> {
            assertThat(f.tenantId()).isEqualTo(tenant);
            assertThat(f.runId()).isEqualTo(runId);
            assertThat(f.driftCount()).isEqualTo(3);
            assertThat(f.batchesChecked()).isEqualTo(10);
        });
        verify(permissions, never()).require(any()); // the system job has no signed-in person
    }

    @Test
    void aCleanScheduledRunPublishesNothing() {
        givenCounts(10, 0);
        when(store.tryRunLock(tenant)).thenReturn(true);
        TenantContext.callAs(tenant, null, service::runScheduled);
        verify(events, never()).publishEvent(any(Object.class));
        verify(store).insertRun(eq(tenant), eq(runId), eq("SCHEDULED"), eq("CLEAN"), any(), any(), any(), eq(null));
    }

    @Test
    void aScheduledRunSkipsATenantAnotherInstanceIsChecking() {
        when(store.tryRunLock(tenant)).thenReturn(false);
        var run = TenantContext.callAs(tenant, null, service::runScheduled);
        assertThat(run).isEmpty();
        verify(store, never()).insertRun(any(), any(), any(), any(), any(), any(), any(), any());
        verify(audit, never()).record(any());
    }
}
