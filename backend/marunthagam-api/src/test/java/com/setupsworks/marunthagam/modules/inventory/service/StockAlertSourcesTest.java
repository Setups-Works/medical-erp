package com.setupsworks.marunthagam.modules.inventory.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.inventory.repository.StockAlertQueries;
import com.setupsworks.marunthagam.modules.notification.api.AlertRecipients;
import com.setupsworks.marunthagam.modules.notification.api.AlertSource.Finding;

import org.junit.jupiter.api.Test;

/** Decision rules of the low-stock and near-expiry alerts (NTF-05); the data comes from a stubbed store. */
class StockAlertSourcesTest {

    private static final UUID TENANT = UUID.randomUUID();
    private static final UUID PERSON = UUID.randomUUID();
    private static final LocalDate TODAY = LocalDate.of(2026, 12, 18);

    private final StockAlertQueries store = mock(StockAlertQueries.class);
    private final AlertRecipients recipients = mock(AlertRecipients.class);

    @Test
    void lowStockNamesTheItemKeysByWeekAndTellsLowStockViewers() {
        UUID item = UUID.randomUUID();
        UUID branch = UUID.randomUUID();
        when(store.lowStock(TENANT)).thenReturn(List.of(new StockAlertQueries.LowItem(item, "Paracetamol 500", branch,
                "Main shop", new BigDecimal("4.0000"), new BigDecimal("10.0000"))));
        when(recipients.holdersOf(TENANT, "inventory.lowstock.view")).thenReturn(List.of(PERSON));

        List<Finding> found = new LowStockAlertSource(store, recipients).scan(TENANT, null, TODAY, Instant.now());

        assertThat(found).hasSize(1);
        Finding f = found.getFirst();
        assertThat(f.key()).isEqualTo(item + ":" + branch + ":2026-W51");
        assertThat(f.recipients()).containsExactly(PERSON);
        assertThat(f.notice().kind()).isEqualTo("LOW_STOCK");
        assertThat(f.notice().body()).contains("Paracetamol 500", "4", "Main shop", "10");
        assertThat(f.notice().link()).isEqualTo("/inventory/low-stock");
        // The next week is a new key, so a medicine that stays low reminds again.
        assertThat(new LowStockAlertSource(store, recipients).scan(TENANT, null, TODAY.plusDays(7), Instant.now())
                .getFirst().key()).endsWith("2026-W52");
    }

    @Test
    void lowStockWithNothingLowAsksNobody() {
        when(store.lowStock(TENANT)).thenReturn(List.of());
        assertThat(new LowStockAlertSource(store, recipients).scan(TENANT, null, TODAY, Instant.now())).isEmpty();
    }

    @Test
    void nearExpiryLooksThresholdDaysAheadAndKeysByBatchAndExpiry() {
        UUID batch = UUID.randomUUID();
        LocalDate expiry = TODAY.plusDays(20);
        when(store.expiring(TENANT, TODAY, TODAY.plusDays(30))).thenReturn(List.of(new StockAlertQueries.ExpiringBatch(
                batch, UUID.randomUUID(), "Amoxicillin", UUID.randomUUID(), "Main shop", "B-77", expiry,
                new BigDecimal("12.0000"))));
        when(recipients.holdersOf(TENANT, "inventory.stock.view")).thenReturn(List.of(PERSON));

        List<Finding> found = new NearExpiryAlertSource(store, recipients).scan(TENANT, 30, TODAY, Instant.now());

        assertThat(found).hasSize(1);
        assertThat(found.getFirst().key()).isEqualTo(batch + ":" + expiry);
        assertThat(found.getFirst().notice().body()).contains("B-77", "Amoxicillin", "07-01-2027", "12");
        verify(store).expiring(TENANT, TODAY, TODAY.plusDays(30));
    }

    @Test
    void nearExpiryWithoutANumberDoesNothing() {
        assertThat(new NearExpiryAlertSource(store, recipients).scan(TENANT, null, TODAY, Instant.now())).isEmpty();
        verify(store, org.mockito.Mockito.never()).expiring(any(), any(), any());
    }
}
