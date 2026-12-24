package com.setupsworks.marunthagam.modules.inventory.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.inventory.api.PendingReceipts;
import com.setupsworks.marunthagam.modules.inventory.repository.NonMovingStore;
import com.setupsworks.marunthagam.modules.inventory.repository.ReorderStore;
import com.setupsworks.marunthagam.modules.inventory.repository.StockStore;
import com.setupsworks.marunthagam.modules.inventory.service.InventoryDashboardService.InventoryTile;
import com.setupsworks.marunthagam.security.PermissionChecker;
import com.setupsworks.marunthagam.security.TenantContext;

import org.junit.jupiter.api.Test;
import org.mockito.Mockito;

/** The dashboard checks its permission, shows real numbers where the data exists and stays honest elsewhere. */
class InventoryDashboardServiceTest {

    private static final Clock CLOCK = Clock.fixed(Instant.parse("2026-12-04T06:00:00Z"), ZoneOffset.UTC);

    private final PermissionChecker permissions = Mockito.mock(PermissionChecker.class);
    private final StockStore store = Mockito.mock(StockStore.class);
    private final ReorderStore reorder = Mockito.mock(ReorderStore.class);
    private final NonMovingStore nonMoving = Mockito.mock(NonMovingStore.class);
    private final PendingReceipts receipts = Mockito.mock(PendingReceipts.class);
    private final InventoryDashboardService service = new InventoryDashboardService(permissions, store,
            reorder, new InventoryProperties(30), nonMoving, new NonMovingProperties(180, 90, 180), receipts, CLOCK);

    @Test
    void everyTileIsReal() {
        UUID tenant = UUID.randomUUID();
        // The window comes from the configured days: today + 30.
        Mockito.when(store.figures(eq(tenant), eq(LocalDate.of(2026, 12, 4)), eq(LocalDate.of(2027, 1, 3))))
                .thenReturn(new StockStore.Figures(new BigDecimal("1250.5"), 3, 2));
        Mockito.when(reorder.needingReorder(tenant)).thenReturn(7L);
        // Dead: 180 days back; the slow window (90 days) does not matter for the class.
        Mockito.when(nonMoving.count(tenant, Instant.parse("2026-06-07T06:00:00Z"), Instant.parse("2026-09-05T06:00:00Z"), 90, 180,
                new NonMovingStore.Filter(null, null, "DEAD"))).thenReturn(4L);
        Mockito.when(receipts.openLines(tenant)).thenReturn(5L);

        var dashboard = TenantContext.callAs(tenant, UUID.randomUUID(), service::get);

        Mockito.verify(permissions).require("inventory.dashboard.view");
        assertThat(dashboard.tiles()).extracting(InventoryTile::key).containsExactly("STOCK_VALUE", "LOW_STOCK",
                "NEAR_EXPIRY", "EXPIRED", "DEAD_STOCK", "PENDING_GRNS");
        assertThat(dashboard.tiles()).extracting(InventoryTile::status).containsOnly("AVAILABLE");
        assertThat(dashboard.tiles()).extracting(InventoryTile::value).containsExactly("1250.5000", "7", "3", "2",
                "4", "5");
        assertThat(dashboard.tiles())
                .allSatisfy(t -> assertThat(t.reason()).isNull());
    }

    @Test
    void noStockIsAGenuineZero() {
        Mockito.when(store.figures(any(), any(), any())).thenReturn(new StockStore.Figures(BigDecimal.ZERO, 0, 0));
        var dashboard = TenantContext.callAs(UUID.randomUUID(), UUID.randomUUID(), service::get);
        assertThat(dashboard.tiles()).extracting(InventoryTile::value).containsExactly("0.0000", "0", "0", "0", "0",
                "0");
    }
}
