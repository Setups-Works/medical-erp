package com.setupsworks.meno.modules.sales.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.UUID;

import com.setupsworks.meno.modules.sales.service.RetailDashboardService.RetailTile;
import com.setupsworks.meno.security.PermissionChecker;
import com.setupsworks.meno.security.TenantContext;

import org.junit.jupiter.api.Test;
import org.mockito.Mockito;

/** The dashboard checks its permission and never invents a number while there is no sales data. */
class RetailDashboardServiceTest {

    @Test
    void everyTileIsNotAvailableWithNoValue() {
        PermissionChecker permissions = Mockito.mock(PermissionChecker.class);
        RetailDashboardService service = new RetailDashboardService(permissions);

        var dashboard = TenantContext.callAs(UUID.randomUUID(), UUID.randomUUID(), service::get);

        Mockito.verify(permissions).require("sales.dashboard.view");
        assertThat(dashboard.tiles()).extracting(RetailTile::key).containsExactly("COUNTER_SALES", "BILLS_TODAY",
                "COLLECTIONS_BY_MODE", "RETURNS", "TOP_ITEMS");
        assertThat(dashboard.tiles()).allSatisfy(t -> {
            assertThat(t.status()).isEqualTo("NOT_AVAILABLE");
            assertThat(t.value()).isNull();
            assertThat(t.reason()).isNotBlank();
        });
    }
}
