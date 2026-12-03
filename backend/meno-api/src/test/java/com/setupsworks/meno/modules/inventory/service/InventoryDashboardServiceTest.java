package com.setupsworks.meno.modules.inventory.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.UUID;

import com.setupsworks.meno.modules.inventory.service.InventoryDashboardService.InventoryTile;
import com.setupsworks.meno.security.PermissionChecker;
import com.setupsworks.meno.security.TenantContext;

import org.junit.jupiter.api.Test;
import org.mockito.Mockito;

/** The dashboard checks its permission and never invents a number while there is no stock data. */
class InventoryDashboardServiceTest {

    @Test
    void everyTileIsNotAvailableWithNoValue() {
        PermissionChecker permissions = Mockito.mock(PermissionChecker.class);
        InventoryDashboardService service = new InventoryDashboardService(permissions);

        var dashboard = TenantContext.callAs(UUID.randomUUID(), UUID.randomUUID(), service::get);

        Mockito.verify(permissions).require("inventory.dashboard.view");
        assertThat(dashboard.tiles()).extracting(InventoryTile::key).containsExactly("STOCK_VALUE", "LOW_STOCK",
                "NEAR_EXPIRY", "EXPIRED", "DEAD_STOCK", "PENDING_GRNS");
        assertThat(dashboard.tiles()).allSatisfy(t -> {
            assertThat(t.status()).isEqualTo("NOT_AVAILABLE");
            assertThat(t.value()).isNull();
            assertThat(t.reason()).isNotBlank();
        });
    }
}
