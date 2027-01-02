package com.setupsworks.marunthagam.modules.purchase.service;

import java.math.RoundingMode;
import java.util.List;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.purchase.api.SupplierPayables;
import com.setupsworks.marunthagam.modules.purchase.dto.response.PurchaseDashboardResponse;
import com.setupsworks.marunthagam.modules.purchase.dto.response.PurchaseTileResponse;
import com.setupsworks.marunthagam.modules.purchase.repository.OpenLineFilter;
import com.setupsworks.marunthagam.modules.purchase.repository.OpenOrderLineRepository;
import com.setupsworks.marunthagam.modules.purchase.repository.PriceAnalysisRepository;
import com.setupsworks.marunthagam.security.TenantContext;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * The Purchase dashboard (/purchase, PUR-12): issued orders still waiting for goods, their open lines (the same rows as
 * Pending lines and merge), what is owed to suppliers (the same balance as the Financial dashboard) and the medicines
 * whose last purchase rate differs from the one before. All the business's branches; a business with no data shows 0.
 */
@Service
public class PurchaseDashboardService {

    private static final String AVAILABLE = "AVAILABLE";

    private final OpenOrderLineRepository orders;
    private final PriceAnalysisRepository prices;
    private final SupplierPayables payables;

    PurchaseDashboardService(OpenOrderLineRepository orders, PriceAnalysisRepository prices,
            SupplierPayables payables) {
        this.orders = orders;
        this.prices = prices;
        this.payables = payables;
    }

    @Transactional(readOnly = true)
    public PurchaseDashboardResponse get() {
        UUID tenantId = TenantContext.requireTenantId();
        return new PurchaseDashboardResponse(List.of(
                tile("OPEN_POS", Long.toString(orders.countOrders(tenantId))),
                tile("PENDING_GRNS", Long.toString(orders.countLines(OpenLineFilter.all(tenantId)))),
                tile("PAYABLES_DUE", payables.owed(tenantId).setScale(2, RoundingMode.HALF_UP).toPlainString()),
                tile("PRICE_CHANGES", Long.toString(prices.countChangedItems(tenantId)))));
    }

    private static PurchaseTileResponse tile(String key, String value) {
        return new PurchaseTileResponse(key, AVAILABLE, value, null);
    }
}
