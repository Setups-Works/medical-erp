package com.setupsworks.marunthagam.modules.inventory.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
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
import com.setupsworks.marunthagam.modules.inventory.domain.StockReconciliationRun;
import com.setupsworks.marunthagam.modules.inventory.mapper.ReconciliationMapperImpl;
import com.setupsworks.marunthagam.modules.inventory.repository.ReconciliationQueries;
import com.setupsworks.marunthagam.modules.inventory.repository.ReconciliationQueries.Counts;
import com.setupsworks.marunthagam.modules.inventory.repository.StockQueries;
import com.setupsworks.marunthagam.modules.inventory.repository.StockReconciliationRunRepository;
import com.setupsworks.marunthagam.security.TenantContext;

import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.context.ApplicationEventPublisher;

/** Reconciliation runs without a database: what is recorded, audit, the event, the advisory lock. */
class ReconciliationServiceTest {

    private static final Clock CLOCK = Clock.fixed(Instant.parse("2026-12-04T06:00:00Z"), ZoneOffset.UTC);

    private final StockReconciliationRunRepository runs = mock(StockReconciliationRunRepository.class);
    private final ReconciliationQueries store = mock(ReconciliationQueries.class);
    private final StockQueries stock = mock(StockQueries.class);
    private final AuditRecorder audit = mock(AuditRecorder.class);
    private final AuditPeople people = mock(AuditPeople.class);
    private final ApplicationEventPublisher events = mock(ApplicationEventPublisher.class);
    private final ReconciliationService service = new ReconciliationService(runs, store, stock, audit, people,
            events, CLOCK, new ReconciliationMapperImpl());
    private final UUID tenant = UUID.randomUUID();
    private final UUID user = UUID.randomUUID();

    private StockReconciliationRun recorded() {
        ArgumentCaptor<StockReconciliationRun> run = ArgumentCaptor.forClass(StockReconciliationRun.class);
        verify(runs).save(run.capture());
        return run.getValue();
    }

    private void givenCounts(long checked, long drift) {
        when(store.counts(tenant, null)).thenReturn(new Counts(checked, drift));
        when(runs.save(any())).thenAnswer(call -> call.getArgument(0));
        when(people.names(tenant)).thenReturn(Map.of(user, "Ravi Kumar"));
    }

    @Test
    void aManualRunRecordsTheCountsAndAudits() {
        givenCounts(10, 2);

        var run = TenantContext.callAs(tenant, user, service::runNow);

        assertThat(run.trigger()).isEqualTo("MANUAL");
        assertThat(run.status()).isEqualTo("DRIFT");
        assertThat(run.batchesChecked()).isEqualTo(10);
        assertThat(run.driftCount()).isEqualTo(2);
        assertThat(run.requestedBy()).isEqualTo(user);
        assertThat(run.requestedByName()).isEqualTo("Ravi Kumar");
        assertThat(recorded().getTrigger()).isEqualTo("MANUAL");
        assertThat(recorded().getRequestedBy()).isEqualTo(user);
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
            assertThat(f.runId()).isEqualTo(recorded().getId());
            assertThat(f.driftCount()).isEqualTo(3);
            assertThat(f.batchesChecked()).isEqualTo(10);
        });
    }

    @Test
    void aCleanScheduledRunPublishesNothing() {
        givenCounts(10, 0);
        when(store.tryRunLock(tenant)).thenReturn(true);
        TenantContext.callAs(tenant, null, service::runScheduled);
        verify(events, never()).publishEvent(any(Object.class));
        assertThat(recorded().getTrigger()).isEqualTo("SCHEDULED");
        assertThat(recorded().getStatus()).isEqualTo("CLEAN");
        assertThat(recorded().getRequestedBy()).isNull();
    }

    @Test
    void aScheduledRunSkipsATenantAnotherInstanceIsChecking() {
        when(store.tryRunLock(tenant)).thenReturn(false);
        var run = TenantContext.callAs(tenant, null, service::runScheduled);
        assertThat(run).isEmpty();
        verify(runs, never()).save(any());
        verify(audit, never()).record(any());
    }
}
