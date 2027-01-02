package com.setupsworks.marunthagam.modules.inventory.service;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.inventory.api.PendingReceipts;
import com.setupsworks.marunthagam.modules.inventory.domain.StockRules;
import com.setupsworks.marunthagam.modules.inventory.dto.response.InventoryDashboardResponse;
import com.setupsworks.marunthagam.modules.inventory.dto.response.InventoryTileResponse;
import com.setupsworks.marunthagam.modules.inventory.repository.NonMovingQueries;
import com.setupsworks.marunthagam.modules.inventory.repository.ReorderLevelQueries;
import com.setupsworks.marunthagam.modules.inventory.repository.StockQueries;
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

    public static final String AVAILABLE = "AVAILABLE";

    private final StockQueries store;
    private final ReorderLevelQueries reorder;
    private final InventoryProperties properties;
    private final NonMovingQueries nonMoving;
    private final NonMovingProperties nonMovingDays;
    private final PendingReceipts receipts;
    private final Clock clock;

    InventoryDashboardService(StockQueries store, ReorderLevelQueries reorder,
            InventoryProperties properties, NonMovingQueries nonMoving,
            NonMovingProperties nonMovingDays, PendingReceipts receipts, Clock clock) {
        this.nonMoving = nonMoving;
        this.nonMovingDays = nonMovingDays;
        this.receipts = receipts;
        this.store = store;
        this.reorder = reorder;
        this.properties = properties;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public InventoryDashboardResponse get() {
        UUID tenantId = TenantContext.requireTenantId();
        LocalDate today = StockRules.today(clock);
        StockQueries.Figures figures = store.figures(tenantId, today,
                StockRules.nearExpiryLimit(today, properties.nearExpiryDays()));
        return new InventoryDashboardResponse(tiles(figures, reorder.needingReorder(tenantId), deadStock(tenantId), receipts.openLines(tenantId)));
    }

    private long deadStock(UUID tenantId) {
        Instant now = clock.instant();
        return nonMoving.count(tenantId, now.minus(nonMovingDays.deadDays(), ChronoUnit.DAYS),
                now.minus(nonMovingDays.slowWindowDays(), ChronoUnit.DAYS), nonMovingDays.slowWindowDays(),
                nonMovingDays.slowCoverDays(), new NonMovingQueries.Filter(null, null, "DEAD"));
    }

    private static List<InventoryTileResponse> tiles(StockQueries.Figures f, long needingReorder, long deadStock, long pendingLines) {
        return List.of(
                available("STOCK_VALUE", StockRules.text(f.stockValue())),
                available("LOW_STOCK", Long.toString(needingReorder)),
                available("NEAR_EXPIRY", Long.toString(f.nearExpiryBatches())),
                available("EXPIRED", Long.toString(f.expiredBatches())),
                available("DEAD_STOCK", Long.toString(deadStock)),
                available("PENDING_GRNS", Long.toString(pendingLines)));
    }

    private static InventoryTileResponse available(String key, String value) {
        return new InventoryTileResponse(key, AVAILABLE, value, null);
    }
}
