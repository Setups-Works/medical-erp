package com.setupsworks.marunthagam.modules.inventory.service;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.modules.inventory.domain.StockRules;
import com.setupsworks.marunthagam.modules.inventory.repository.StockByCategoryStore;
import com.setupsworks.marunthagam.modules.inventory.repository.StockStore;
import com.setupsworks.marunthagam.security.PermissionChecker;
import com.setupsworks.marunthagam.security.TenantContext;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Stock by batch category (IJX-03): how many batches, how much stock and what it is worth for each category a pharmacy
 * made (cold chain, high value, ...), plus the stock with no category. Read only; needs {@code inventory.stock.view}.
 * Quantities and money are 4-decimal text.
 */
@Service
public class StockByCategoryService {

    private final StockByCategoryStore store;
    private final StockStore stock;
    private final PermissionChecker permissions;

    StockByCategoryService(StockByCategoryStore store, StockStore stock, PermissionChecker permissions) {
        this.store = store;
        this.stock = stock;
        this.permissions = permissions;
    }

    public record CategoryStock(UUID categoryId, String code, String name, boolean active, long batchCount, String qty,
            String value, long missingCostBatches) {
    }

    public record StockByCategory(List<CategoryStock> items, String totalQty, String totalValue, long totalBatches) {
    }

    @Transactional(readOnly = true)
    public StockByCategory report(UUID branchId) {
        permissions.require(StockService.VIEW);
        UUID tenantId = TenantContext.requireTenantId();
        if (branchId != null && !stock.branchExists(tenantId, branchId)) {
            throw new MarunthagamException(HttpStatus.NOT_FOUND, "INVENTORY_BRANCH_NOT_FOUND", "This branch doesn't exist.");
        }
        List<StockByCategoryStore.Row> rows = store.byCategory(tenantId, branchId);
        BigDecimal qty = BigDecimal.ZERO;
        BigDecimal value = BigDecimal.ZERO;
        long batches = 0;
        for (StockByCategoryStore.Row r : rows) {
            qty = qty.add(r.qty());
            value = value.add(r.value());
            batches += r.batchCount();
        }
        return new StockByCategory(rows.stream().map(r -> new CategoryStock(r.categoryId(), r.code(), r.name(),
                r.active(), r.batchCount(), StockRules.text(r.qty()), StockRules.text(r.value()),
                r.missingCostBatches())).toList(), StockRules.text(qty), StockRules.text(value), batches);
    }
}
