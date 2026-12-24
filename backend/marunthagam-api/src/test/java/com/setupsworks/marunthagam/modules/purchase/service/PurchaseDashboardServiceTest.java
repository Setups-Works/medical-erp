package com.setupsworks.marunthagam.modules.purchase.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.purchase.api.SupplierPayables;
import com.setupsworks.marunthagam.modules.purchase.repository.OrderReceiptStore;
import com.setupsworks.marunthagam.modules.purchase.repository.PriceAnalysisStore;
import com.setupsworks.marunthagam.modules.purchase.service.PurchaseDashboardService.PurchaseTile;
import com.setupsworks.marunthagam.security.PermissionChecker;
import com.setupsworks.marunthagam.security.TenantContext;

import org.junit.jupiter.api.Test;

/** Every tile is a real figure of the signed-in business, as text. */
class PurchaseDashboardServiceTest {

    @Test
    void everyTileIsReal() {
        UUID tenant = UUID.randomUUID();
        PermissionChecker permissions = mock(PermissionChecker.class);
        OrderReceiptStore orders = mock(OrderReceiptStore.class);
        PriceAnalysisStore prices = mock(PriceAnalysisStore.class);
        SupplierPayables payables = mock(SupplierPayables.class);
        when(orders.openOrders(tenant)).thenReturn(2L);
        when(orders.count(tenant, PendingReceiptsAdapter.ANY)).thenReturn(5L);
        when(prices.changedItems(tenant)).thenReturn(3L);
        when(payables.owed(tenant)).thenReturn(new BigDecimal("1250.5000"));

        var dashboard = TenantContext.callAs(tenant, UUID.randomUUID(),
                new PurchaseDashboardService(permissions, orders, prices, payables)::get);

        verify(permissions).require("purchase.dashboard.view");
        assertThat(dashboard.tiles()).extracting(PurchaseTile::key).containsExactly("OPEN_POS", "PENDING_GRNS",
                "PAYABLES_DUE", "PRICE_CHANGES");
        assertThat(dashboard.tiles()).extracting(PurchaseTile::value).containsExactly("2", "5", "1250.50", "3");
        assertThat(dashboard.tiles()).extracting(PurchaseTile::status).containsOnly("AVAILABLE");
    }
}
