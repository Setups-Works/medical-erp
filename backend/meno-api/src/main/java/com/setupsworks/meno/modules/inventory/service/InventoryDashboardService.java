package com.setupsworks.meno.modules.inventory.service;

import java.time.Clock;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import com.setupsworks.meno.modules.inventory.domain.StockRules;
import com.setupsworks.meno.modules.inventory.repository.ReorderStore;
import com.setupsworks.meno.modules.inventory.repository.StockStore;
import com.setupsworks.meno.security.PermissionChecker;
import com.setupsworks.meno.security.TenantContext;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * The Inventory dashboard (/dashboard/inventory, DSH-04). STOCK_VALUE, NEAR_EXPIRY and EXPIRED are real, read from the
 * stock ledger tables over all the tenant's branches (a tenant with no stock honestly shows 0). LOW_STOCK counts the medicines
 * (per branch) with a reorder level whose stock is at or below it, nothing on hand included (a tenant that has set no
 * levels honestly shows 0), DEAD_STOCK needs sales history and PENDING_GRNS needs goods receipts, none of which exist, so they
 * stay {@code NOT_AVAILABLE} with no value. The tiles are built in one place ({@link #tiles}). The near-expiry window
 * is configuration ({@link InventoryProperties}); stock value uses the unconfirmed batch-cost rule of
 * {@link StockRules}. The dead-stock days are not a confirmed rule yet, so no threshold exists here.
 */
@Service
public class InventoryDashboardService {

    public static final String VIEW = "inventory.dashboard.view";

    public static final String NOT_AVAILABLE = "NOT_AVAILABLE";

    public static final String AVAILABLE = "AVAILABLE";

    private final PermissionChecker permissions;
    private final StockStore store;
    private final ReorderStore reorder;
    private final InventoryProperties properties;
    private final Clock clock;

    InventoryDashboardService(PermissionChecker permissions, StockStore store, ReorderStore reorder,
            InventoryProperties properties, Clock clock) {
        this.permissions = permissions;
        this.store = store;
        this.reorder = reorder;
        this.properties = properties;
        this.clock = clock;
    }

    /**
     * One headline number. {@code status} is NOT_AVAILABLE until its data exists (then {@code value} is null and
     * {@code reason} says why in plain English) or AVAILABLE (then {@code value} is a decimal string, never a JSON
     * number: money with 4 decimals, a count as whole-number text).
     */
    public record InventoryTile(String key, String status, String value, String reason) {
    }

    public record InventoryDashboard(List<InventoryTile> tiles) {
    }

    @Transactional(readOnly = true)
    public InventoryDashboard get() {
        permissions.require(VIEW);
        UUID tenantId = TenantContext.requireTenantId();
        LocalDate today = StockRules.today(clock);
        StockStore.Figures figures = store.figures(tenantId, today,
                StockRules.nearExpiryLimit(today, properties.nearExpiryDays()));
        return new InventoryDashboard(tiles(figures, reorder.needingReorder(tenantId)));
    }

    private static List<InventoryTile> tiles(StockStore.Figures f, long needingReorder) {
        return List.of(
                available("STOCK_VALUE", StockRules.text(f.stockValue())),
                available("LOW_STOCK", Long.toString(needingReorder)),
                available("NEAR_EXPIRY", Long.toString(f.nearExpiryBatches())),
                available("EXPIRED", Long.toString(f.expiredBatches())),
                unavailable("DEAD_STOCK",
                        "Needs sales history and the no-movement days (a rule still to be confirmed)."),
                unavailable("PENDING_GRNS", "Needs purchase receipts, GRN (not built yet)."));
    }

    private static InventoryTile available(String key, String value) {
        return new InventoryTile(key, AVAILABLE, value, null);
    }

    private static InventoryTile unavailable(String key, String reason) {
        return new InventoryTile(key, NOT_AVAILABLE, null, reason);
    }
}
