package com.setupsworks.marunthagam.modules.inventory.service;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.modules.inventory.domain.LowStockState;
import com.setupsworks.marunthagam.modules.inventory.domain.LowStockView;
import com.setupsworks.marunthagam.modules.inventory.domain.ReorderRules;
import com.setupsworks.marunthagam.modules.inventory.domain.StockRules;
import com.setupsworks.marunthagam.modules.inventory.repository.ReorderStore;
import com.setupsworks.marunthagam.modules.inventory.repository.ReorderStore.Counts;
import com.setupsworks.marunthagam.modules.inventory.repository.ReorderStore.LowRow;
import com.setupsworks.marunthagam.modules.inventory.repository.StockStore;
import com.setupsworks.marunthagam.security.PermissionChecker;
import com.setupsworks.marunthagam.security.TenantContext;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Low stock (/inventory/low-stock, INV-06), read only: the medicines that have a reorder level and are at or below it,
 * per branch. Needs {@code inventory.lowstock.view}. A medicine with no reorder level is never listed (there is no
 * default level). The rules (LOW / OUT / suggested order quantity) are in {@link ReorderRules}.
 */
@Service
public class LowStockService {

    public static final String VIEW = "inventory.lowstock.view";

    private final ReorderStore store;
    private final StockStore stock;
    private final PermissionChecker permissions;

    LowStockService(ReorderStore store, StockStore stock, PermissionChecker permissions) {
        this.store = store;
        this.stock = stock;
        this.permissions = permissions;
    }

    /** Quantities are 4-decimal strings; {@code maxQty}, {@code reorderQty} and {@code suggestedOrderQty} may be null. */
    public record LowStockLine(UUID itemId, String itemCode, String itemName, UUID branchId, String branchName,
            String onHandQty, String minQty, String maxQty, String reorderQty, String suggestedOrderQty,
            LowStockState state) {
    }

    /** Over every level matching q and branchId, whatever the view, so the tabs can show their counts. */
    public record LowStockSummary(long lowCount, long outCount, long levelsSetCount) {
    }

    /** API_GUIDELINES.md page envelope plus the summary. */
    public record LowStockPage(List<LowStockLine> items, int page, int size, long totalItems, int totalPages,
            LowStockSummary summary) {
    }

    @Transactional(readOnly = true)
    public LowStockPage list(String q, UUID branchId, LowStockView view, int page, int size) {
        permissions.require(VIEW);
        UUID tenantId = TenantContext.requireTenantId();
        String search = StockService.search(q);
        if (branchId != null && !stock.branchExists(tenantId, branchId)) {
            throw new MarunthagamException(HttpStatus.NOT_FOUND, "INVENTORY_BRANCH_NOT_FOUND", "This branch doesn't exist.");
        }
        Counts counts = store.counts(tenantId, branchId, search);
        long total = store.countRows(tenantId, branchId, search, view);
        long offset = (long) page * size; // long maths: page * size from the query string must not wrap
        List<LowStockLine> rows = offset >= total ? List.of()
                : store.rows(tenantId, branchId, search, view, (int) offset, size).stream()
                        .map(LowStockService::line).toList();
        return new LowStockPage(rows, page, size, total, StockService.pages(total, size),
                new LowStockSummary(counts.low(), counts.out(), counts.levelsSet()));
    }

    private static LowStockLine line(LowRow r) {
        LowStockState state = ReorderRules.state(r.onHand(), r.minQty());
        BigDecimal suggested = ReorderRules.suggestedOrderQty(state, r.onHand(), r.maxQty(), r.reorderQty());
        return new LowStockLine(r.itemId(), r.itemCode(), r.itemName(), r.branchId(), r.branchName(),
                StockRules.text(r.onHand()), StockRules.text(r.minQty()), optional(r.maxQty()),
                optional(r.reorderQty()), optional(suggested), state);
    }

    static String optional(BigDecimal v) {
        return v == null ? null : StockRules.text(v);
    }
}
