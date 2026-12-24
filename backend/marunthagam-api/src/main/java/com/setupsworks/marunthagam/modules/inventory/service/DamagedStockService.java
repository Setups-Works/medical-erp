package com.setupsworks.marunthagam.modules.inventory.service;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.modules.inventory.domain.DamagedStockView;
import com.setupsworks.marunthagam.modules.inventory.domain.StockRules;
import com.setupsworks.marunthagam.modules.inventory.repository.DamagedStockStore;
import com.setupsworks.marunthagam.modules.inventory.repository.DamagedStockStore.Row;
import com.setupsworks.marunthagam.modules.inventory.repository.StockStore;
import com.setupsworks.marunthagam.security.PermissionChecker;
import com.setupsworks.marunthagam.security.TenantContext;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Damage management (/inventory/damaged, MKT-04): the damaged stock bucket. Stock is "damaged" once an approved stock
 * adjustment with the damage reason took it off the shelves, so it is already out of saleable stock; this lists those
 * quantities per batch with what breakage claims already ask for, so the rest can be claimed. Read-only; needs
 * {@code inventory.adjustment.view}. Rules chosen by the builder, Prakalya to confirm: only the DAMAGE reason counts
 * (not theft, sample or correction); a claim counts while it is open, submitted or settled (not rejected or cancelled)
 * and is matched to the batch by medicine, batch number, expiry date and branch; destroying stock (CMP-14) is not tracked.
 */
@Service
public class DamagedStockService {

    public static final String VIEW = "inventory.adjustment.view";

    /** The stock adjustment reason and the supplier claim type that mean damage (platform lists, not tenant options). */
    static final String DAMAGE_REASON = "DAMAGE";
    static final String BREAKAGE_CLAIM = "BREAKAGE";

    private final DamagedStockStore store;
    private final StockStore stock;
    private final PermissionChecker permissions;

    DamagedStockService(DamagedStockStore store, StockStore stock, PermissionChecker permissions) {
        this.store = store;
        this.stock = stock;
        this.permissions = permissions;
    }

    /** Quantities and money are decimal text with 4 decimals; unitCost and value are null when no cost is known. */
    public record DamagedLine(UUID batchId, UUID itemId, UUID branchId, String itemCode, String itemName, String branchName, String batchNo,
            LocalDate expiryDate, String damagedQty, String claimedQty, String unclaimedQty, String unitCost,
            String value, Instant lastDamagedAt) {
    }

    public record DamagedTotals(String damagedQty, String unclaimedQty, String value) {
    }

    /** totalItems and totals cover the whole filtered list, not just this page. */
    public record DamagedPage(List<DamagedLine> items, int page, int size, long totalItems, int totalPages,
            DamagedTotals totals) {
    }

    @Transactional(readOnly = true)
    public DamagedPage list(String q, UUID branchId, DamagedStockView view, int page, int size) {
        permissions.require(VIEW);
        UUID tenantId = TenantContext.requireTenantId();
        String search = StockService.search(q);
        if (branchId != null && !stock.branchExists(tenantId, branchId)) {
            throw new MarunthagamException(HttpStatus.NOT_FOUND, "INVENTORY_BRANCH_NOT_FOUND", "This branch doesn't exist.");
        }
        DamagedStockStore.Totals totals = store.totals(tenantId, DAMAGE_REASON, BREAKAGE_CLAIM, branchId, search, view);
        long offset = (long) page * size; // long maths: page * size from the query string must not wrap
        List<DamagedLine> rows = offset >= totals.batchCount() ? List.of()
                : store.page(tenantId, DAMAGE_REASON, BREAKAGE_CLAIM, branchId, search, view, (int) offset, size)
                        .stream().map(DamagedStockService::line).toList();
        return new DamagedPage(rows, page, size, totals.batchCount(), StockService.pages(totals.batchCount(), size),
                new DamagedTotals(StockRules.text(totals.damagedQty()), StockRules.text(totals.unclaimedQty()),
                        StockRules.text(totals.value())));
    }

    private static DamagedLine line(Row r) {
        BigDecimal unclaimed = r.damagedQty().subtract(r.claimedQty()).max(BigDecimal.ZERO);
        BigDecimal value = StockRules.batchValue(r.damagedQty(), StockRules.unitCost(r.landedCost(), r.purchaseRate()));
        BigDecimal cost = StockRules.unitCost(r.landedCost(), r.purchaseRate());
        return new DamagedLine(r.batchId(), r.itemId(), r.branchId(), r.itemCode(), r.itemName(), r.branchName(),
                r.batchNo(), r.expiryDate(), StockRules.text(r.damagedQty()), StockRules.text(r.claimedQty()),
                StockRules.text(unclaimed), cost == null ? null : StockRules.text(cost),
                value == null ? null : StockRules.text(value), r.lastDamagedAt());
    }
}
