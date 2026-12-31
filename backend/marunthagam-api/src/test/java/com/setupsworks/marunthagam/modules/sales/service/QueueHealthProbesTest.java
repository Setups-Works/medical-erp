package com.setupsworks.marunthagam.modules.sales.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.platform.api.TenantHealthProbe.HealthCheck;
import com.setupsworks.marunthagam.modules.platform.api.TenantHealthProbe.Status;
import com.setupsworks.marunthagam.modules.platform.api.TenantHealthProbe.Thresholds;
import com.setupsworks.marunthagam.modules.sales.repository.SalesHealthStore;
import com.setupsworks.marunthagam.modules.sales.repository.SalesHealthStore.Waiting;
import com.setupsworks.marunthagam.modules.tenancy.api.SettingsFacade;

import org.junit.jupiter.api.Test;

/** The e-invoice and e-way queues (PLT-40): the oldest wait decides the colour; e-invoicing off is not applicable. */
class QueueHealthProbesTest {

    private static final Instant NOW = Instant.parse("2026-12-22T10:00:00Z");
    private static final Thresholds T = new Thresholds(24, 72, 24, 72, 7, 30, 36, 72, 5);
    private final SalesHealthStore store = mock(SalesHealthStore.class);
    private final SettingsFacade settings = mock(SettingsFacade.class);
    private final UUID tenant = UUID.randomUUID();

    private static Waiting waiting(String label, int hoursAgo) {
        return new Waiting(UUID.randomUUID(), label, NOW.minus(Duration.ofHours(hoursAgo)));
    }

    @Test
    void eInvoicingOffIsNotApplicableAndNeverReadsTheQueue() {
        when(settings.flag("einvoice.enabled")).thenReturn(false);
        HealthCheck c = new QueueHealthProbes.EInvoiceQueue(store, settings).check(tenant, NOW, T);
        assertThat(c.status()).isEqualTo(Status.NOT_APPLICABLE);
        org.mockito.Mockito.verifyNoInteractions(store);
    }

    @Test
    void anEmptyEInvoiceQueueIsHealthy() {
        when(settings.flag("einvoice.enabled")).thenReturn(true);
        when(store.countPendingEInvoices(tenant)).thenReturn(0L);
        assertThat(new QueueHealthProbes.EInvoiceQueue(store, settings).check(tenant, NOW, T).status()).isEqualTo(Status.OK);
    }

    @Test
    void theEInvoiceQueueAgesFromAmberToRed() {
        when(settings.flag("einvoice.enabled")).thenReturn(true);
        QueueHealthProbes.EInvoiceQueue probe = new QueueHealthProbes.EInvoiceQueue(store, settings);
        when(store.countPendingEInvoices(tenant)).thenReturn(2L);
        when(store.pendingEInvoices(tenant, 5)).thenReturn(List.of(waiting("WS-1 · Ravi Stores", 24)));
        assertThat(probe.check(tenant, NOW, T).status()).isEqualTo(Status.OK);
        when(store.pendingEInvoices(tenant, 5)).thenReturn(List.of(waiting("WS-1 · Ravi Stores", 30), waiting("WS-2", 2)));
        HealthCheck amber = probe.check(tenant, NOW, T);
        assertThat(amber.status()).isEqualTo(Status.WARNING);
        assertThat(amber.count()).isEqualTo(2);
        assertThat(amber.detail()).contains("2 invoices are waiting").contains("30 hours ago");
        assertThat(amber.fixPath()).isEqualTo("/gst/e-invoices");
        assertThat(amber.fixPermission()).isEqualTo("sales.invoice.view");
        when(store.pendingEInvoices(tenant, 5)).thenReturn(List.of(waiting("WS-1", 100)));
        assertThat(probe.check(tenant, NOW, T).status()).isEqualTo(Status.CRITICAL);
        assertThat(probe.check(tenant, NOW, T).detail()).contains("4 days ago");
    }

    @Test
    void theEwayQueueUsesTheSameAgeRules() {
        QueueHealthProbes.EwayQueue probe = new QueueHealthProbes.EwayQueue(store);
        when(store.countPreparedEwayBills(tenant)).thenReturn(0L);
        assertThat(probe.check(tenant, NOW, T).status()).isEqualTo(Status.OK);
        when(store.countPreparedEwayBills(tenant)).thenReturn(1L);
        when(store.preparedEwayBills(tenant, 5)).thenReturn(List.of(waiting("WS-3 · Ravi Stores", 25)));
        HealthCheck c = probe.check(tenant, NOW, T);
        assertThat(c.status()).isEqualTo(Status.WARNING);
        assertThat(c.detail()).contains("1 e-way bill is prepared and not generated yet");
        assertThat(c.fixPath()).isEqualTo("/gst/eway-bills");
        assertThat(c.fixPermission()).isEqualTo("sales.eway.view");
    }
}
