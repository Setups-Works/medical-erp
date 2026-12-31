package com.setupsworks.marunthagam.modules.inventory.service;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.inventory.api.PendingReceipts;
import com.setupsworks.marunthagam.modules.inventory.domain.StockRules;
import com.setupsworks.marunthagam.modules.inventory.repository.NonMovingStore;
import com.setupsworks.marunthagam.modules.inventory.repository.ReorderStore;
import com.setupsworks.marunthagam.modules.inventory.repository.StockStore;
import com.setupsworks.marunthagam.security.PermissionChecker;
import com.setupsworks.marunthagam.security.TenantContext;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * The Inventory dashboard (/dashboard/inventory, DSH-04). STOCK_VALUE, NEAR_EXPIRY and EXPIRED are real, read from the
 * stock ledger tables over all the tenant's branches (a tenant with no stock honestly shows 0). LOW_STOCK counts the medicines
 * (per branch) with a reorder level whose stock is at or below it, nothing on hand included (a tenant that has set no
 * levels honestly shows 0), DEAD_STOCK the medicines (per branch) the Dead and slow-moving stock page calls dead, with the
 * same configured days, and PENDING_GRNS the purchase order lines still to come. The near-expiry window
 * is configuration ({@link InventoryProperties}); stock value uses the unconfirmed batch-cost rule of
 * {@link StockRules}.
 */
@Service
public class InventoryDashboardService {

    public static final String VIEW = "inventory.dashboard.view";

    public static final String AVAILABLE = "AVAILABLE";

    private final PermissionChecker permissions;
    private final StockStore store;
    private final ReorderStore reorder;
    private final InventoryProperties properties;
    private final NonMovingStore nonMoving;
    private final NonMovingProperties nonMovingDays;
    private final PendingReceipts receipts;
    private final Clock clock;

    InventoryDashboardService(PermissionChecker permissions, StockStore store, ReorderStore reorder,
            InventoryProperties properties, NonMovingStore nonMoving,
            NonMovingProperties nonMovingDays, PendingReceipts receipts, Clock clock) {
        this.nonMoving = nonMoving;
        this.nonMovingDays = nonMovingDays;
        this.receipts = receipts;
        this.permissions = permissions;
        this.store = store;
        this.reorder = reorder;
        this.properties = properties;
        this.clock = clock;
    }

    /**
     * One headline number. {@code value} is a decimal string, never a JSON number: money with 4 decimals, a count as
     * whole-number text. {@code status} NOT_AVAILABLE (with a {@code reason}, no value) stays in the contract for a figure that can't be worked out.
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
        return new InventoryDashboard(tiles(figures, reorder.needingReorder(tenantId), deadStock(tenantId), receipts.openLines(tenantId)));
    }

    private long deadStock(UUID tenantId) {
        Instant now = clock.instant();
        return nonMoving.count(tenantId, now.minus(nonMovingDays.deadDays(), ChronoUnit.DAYS),
                now.minus(nonMovingDays.slowWindowDays(), ChronoUnit.DAYS), nonMovingDays.slowWindowDays(),
                nonMovingDays.slowCoverDays(), new NonMovingStore.Filter(null, null, "DEAD"));
    }

    private static List<InventoryTile> tiles(StockStore.Figures f, long needingReorder, long deadStock, long pendingLines) {
        return List.of(
                available("STOCK_VALUE", StockRules.text(f.stockValue())),
                available("LOW_STOCK", Long.toString(needingReorder)),
                available("NEAR_EXPIRY", Long.toString(f.nearExpiryBatches())),
                available("EXPIRED", Long.toString(f.expiredBatches())),
                available("DEAD_STOCK", Long.toString(deadStock)),
                available("PENDING_GRNS", Long.toString(pendingLines)));
    }

    private static InventoryTile available(String key, String value) {
        return new InventoryTile(key, AVAILABLE, value, null);
    }
}
