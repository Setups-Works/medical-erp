package com.setupsworks.marunthagam.modules.inventory.service;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

import com.setupsworks.marunthagam.common.error.ErrorKind;
import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.modules.inventory.domain.StockRules;
import com.setupsworks.marunthagam.modules.inventory.dto.response.StockByCategoryResponse;
import com.setupsworks.marunthagam.modules.inventory.mapper.StockByCategoryMapper;
import com.setupsworks.marunthagam.modules.inventory.repository.StockByCategoryQueries;
import com.setupsworks.marunthagam.modules.inventory.repository.StockQueries;
import com.setupsworks.marunthagam.security.TenantContext;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Stock by batch category (IJX-03): how many batches, how much stock and what it is worth for each category a pharmacy
 * made (cold chain, high value, ...), plus the stock with no category. Read only; needs {@code inventory.stock.view}.
 * Quantities and money are 4-decimal text.
 */
@Service
public class StockByCategoryService {

    private final StockByCategoryQueries store;
    private final StockQueries stock;
    private final StockByCategoryMapper mapper;

    StockByCategoryService(StockByCategoryQueries store, StockQueries stock, StockByCategoryMapper mapper) {
        this.mapper = mapper;
        this.store = store;
        this.stock = stock;
    }

    @Transactional(readOnly = true)
    public StockByCategoryResponse report(UUID branchId) {
        UUID tenantId = TenantContext.requireTenantId();
        if (branchId != null && !stock.branchExists(tenantId, branchId)) {
            throw new MarunthagamException(ErrorKind.NOT_FOUND, "INVENTORY_BRANCH_NOT_FOUND", "This branch doesn't exist.");
        }
        List<StockByCategoryQueries.Row> rows = store.byCategory(tenantId, branchId);
        BigDecimal qty = BigDecimal.ZERO;
        BigDecimal value = BigDecimal.ZERO;
        long batches = 0;
        for (StockByCategoryQueries.Row r : rows) {
            qty = qty.add(r.qty());
            value = value.add(r.value());
            batches += r.batchCount();
        }
        return new StockByCategoryResponse(rows.stream().map(mapper::toRow).toList(), StockRules.text(qty), StockRules.text(value), batches);
    }
}
