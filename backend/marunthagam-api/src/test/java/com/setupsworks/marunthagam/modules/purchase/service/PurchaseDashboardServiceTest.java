package com.setupsworks.marunthagam.modules.purchase.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.purchase.api.SupplierPayables;
import com.setupsworks.marunthagam.modules.purchase.repository.OpenLineFilter;
import com.setupsworks.marunthagam.modules.purchase.repository.OpenOrderLineRepository;
import com.setupsworks.marunthagam.modules.purchase.repository.PriceAnalysisRepository;
import com.setupsworks.marunthagam.modules.purchase.dto.response.PurchaseTileResponse;
import com.setupsworks.marunthagam.security.TenantContext;

import org.junit.jupiter.api.Test;

/** Every tile is a real figure of the signed-in business, as text. */
class PurchaseDashboardServiceTest {

    @Test
    void everyTileIsReal() {
        UUID tenant = UUID.randomUUID();
        OpenOrderLineRepository orders = mock(OpenOrderLineRepository.class);
        PriceAnalysisRepository prices = mock(PriceAnalysisRepository.class);
        SupplierPayables payables = mock(SupplierPayables.class);
        when(orders.countOrders(tenant)).thenReturn(2L);
        when(orders.countLines(OpenLineFilter.all(tenant))).thenReturn(5L);
        when(prices.countChangedItems(tenant)).thenReturn(3L);
        when(payables.owed(tenant)).thenReturn(new BigDecimal("1250.5000"));

        var dashboard = TenantContext.callAs(tenant, UUID.randomUUID(),
                new PurchaseDashboardService(orders, prices, payables)::get);

        assertThat(dashboard.tiles()).extracting(PurchaseTileResponse::key).containsExactly("OPEN_POS", "PENDING_GRNS",
                "PAYABLES_DUE", "PRICE_CHANGES");
        assertThat(dashboard.tiles()).extracting(PurchaseTileResponse::value).containsExactly("2", "5", "1250.50", "3");
        assertThat(dashboard.tiles()).extracting(PurchaseTileResponse::status).containsOnly("AVAILABLE");
    }
}
