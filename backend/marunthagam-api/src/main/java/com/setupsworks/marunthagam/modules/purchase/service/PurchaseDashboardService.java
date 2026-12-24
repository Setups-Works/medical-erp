package com.setupsworks.marunthagam.modules.purchase.service;

import java.math.RoundingMode;
import java.util.List;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.purchase.api.SupplierPayables;
import com.setupsworks.marunthagam.modules.purchase.repository.OrderReceiptStore;
import com.setupsworks.marunthagam.modules.purchase.repository.PriceAnalysisStore;
import com.setupsworks.marunthagam.security.PermissionChecker;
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

    public static final String VIEW = "purchase.dashboard.view";

    public static final String AVAILABLE = "AVAILABLE";

    private final PermissionChecker permissions;
    private final OrderReceiptStore orders;
    private final PriceAnalysisStore prices;
    private final SupplierPayables payables;

    PurchaseDashboardService(PermissionChecker permissions, OrderReceiptStore orders, PriceAnalysisStore prices,
            SupplierPayables payables) {
        this.permissions = permissions;
        this.orders = orders;
        this.prices = prices;
        this.payables = payables;
    }

    /**
     * One headline number. {@code value} is text, never a JSON number: a whole number for a count, 2 decimals for money.
     * {@code status} NOT_AVAILABLE (with a {@code reason} and no value) stays in the contract for a figure that can't be worked out.
     */
    public record PurchaseTile(String key, String status, String value, String reason) {
    }

    public record PurchaseDashboard(List<PurchaseTile> tiles) {
    }

    @Transactional(readOnly = true)
    public PurchaseDashboard get() {
        permissions.require(VIEW);
        UUID tenantId = TenantContext.requireTenantId();
        return new PurchaseDashboard(List.of(
                tile("OPEN_POS", Long.toString(orders.openOrders(tenantId))),
                tile("PENDING_GRNS", Long.toString(orders.count(tenantId, PendingReceiptsAdapter.ANY))),
                tile("PAYABLES_DUE", payables.owed(tenantId).setScale(2, RoundingMode.HALF_UP).toPlainString()),
                tile("PRICE_CHANGES", Long.toString(prices.changedItems(tenantId)))));
    }

    private static PurchaseTile tile(String key, String value) {
        return new PurchaseTile(key, AVAILABLE, value, null);
    }
}
