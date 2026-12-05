package com.setupsworks.meno.modules.inventory.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.UUID;

import com.setupsworks.meno.modules.inventory.repository.ReorderStore;
import com.setupsworks.meno.modules.inventory.repository.StockStore;
import com.setupsworks.meno.modules.inventory.service.InventoryDashboardService.InventoryTile;
import com.setupsworks.meno.security.PermissionChecker;
import com.setupsworks.meno.security.TenantContext;

import org.junit.jupiter.api.Test;
import org.mockito.Mockito;

/** The dashboard checks its permission, shows real numbers where the data exists and stays honest elsewhere. */
class InventoryDashboardServiceTest {

    private static final Clock CLOCK = Clock.fixed(Instant.parse("2026-12-04T06:00:00Z"), ZoneOffset.UTC);

    private final PermissionChecker permissions = Mockito.mock(PermissionChecker.class);
    private final StockStore store = Mockito.mock(StockStore.class);
    private final ReorderStore reorder = Mockito.mock(ReorderStore.class);
    private final InventoryDashboardService service = new InventoryDashboardService(permissions, store,
            reorder, new InventoryProperties(30), CLOCK);

    @Test
    void stockAndLowStockTilesAreRealAndTheRestAreNotAvailable() {
        UUID tenant = UUID.randomUUID();
        // The window comes from the configured days: today + 30.
        Mockito.when(store.figures(eq(tenant), eq(LocalDate.of(2026, 12, 4)), eq(LocalDate.of(2027, 1, 3))))
                .thenReturn(new StockStore.Figures(new BigDecimal("1250.5"), 3, 2));
        Mockito.when(reorder.needingReorder(tenant)).thenReturn(7L);

        var dashboard = TenantContext.callAs(tenant, UUID.randomUUID(), service::get);

        Mockito.verify(permissions).require("inventory.dashboard.view");
        assertThat(dashboard.tiles()).extracting(InventoryTile::key).containsExactly("STOCK_VALUE", "LOW_STOCK",
                "NEAR_EXPIRY", "EXPIRED", "DEAD_STOCK", "PENDING_GRNS");
        assertThat(dashboard.tiles()).extracting(InventoryTile::status).containsExactly("AVAILABLE", "AVAILABLE",
                "AVAILABLE", "AVAILABLE", "NOT_AVAILABLE", "NOT_AVAILABLE");
        assertThat(dashboard.tiles()).extracting(InventoryTile::value).containsExactly("1250.5000", "7", "3", "2",
                null, null);
        assertThat(dashboard.tiles()).filteredOn(t -> t.status().equals("NOT_AVAILABLE"))
                .allSatisfy(t -> assertThat(t.reason()).isNotBlank());
        assertThat(dashboard.tiles()).filteredOn(t -> t.status().equals("AVAILABLE"))
                .allSatisfy(t -> assertThat(t.reason()).isNull());
    }

    @Test
    void noStockIsAGenuineZero() {
        Mockito.when(store.figures(any(), any(), any())).thenReturn(new StockStore.Figures(BigDecimal.ZERO, 0, 0));
        var dashboard = TenantContext.callAs(UUID.randomUUID(), UUID.randomUUID(), service::get);
        assertThat(dashboard.tiles()).extracting(InventoryTile::value).containsExactly("0.0000", "0", "0", "0", null,
                null);
    }
}
