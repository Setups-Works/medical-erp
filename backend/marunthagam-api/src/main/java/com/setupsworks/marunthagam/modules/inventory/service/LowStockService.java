package com.setupsworks.marunthagam.modules.inventory.service;

import java.util.List;
import java.util.UUID;

import com.setupsworks.marunthagam.common.error.ErrorKind;
import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.modules.inventory.domain.LowStockState;
import com.setupsworks.marunthagam.modules.inventory.domain.ReorderRules;
import com.setupsworks.marunthagam.modules.inventory.dto.request.LowStockView;
import com.setupsworks.marunthagam.modules.inventory.dto.response.LowStockLineResponse;
import com.setupsworks.marunthagam.modules.inventory.dto.response.LowStockPageResponse;
import com.setupsworks.marunthagam.modules.inventory.mapper.ReorderLevelMapper;
import com.setupsworks.marunthagam.modules.inventory.repository.ReorderLevelQueries;
import com.setupsworks.marunthagam.modules.inventory.repository.ReorderLevelQueries.Counts;
import com.setupsworks.marunthagam.modules.inventory.repository.ReorderLevelQueries.LowRow;
import com.setupsworks.marunthagam.modules.inventory.repository.StockQueries;
import com.setupsworks.marunthagam.security.TenantContext;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Low stock (/inventory/low-stock, INV-06), read only: the medicines that have a reorder level and are at or below it,
 * per branch. Needs {@code inventory.lowstock.view}. A medicine with no reorder level is never listed (there is no
 * default level). The rules (LOW / OUT / suggested order quantity) are in {@link ReorderRules}.
 */
@Service
public class LowStockService {

    private final ReorderLevelQueries store;
    private final StockQueries stock;
    private final ReorderLevelMapper mapper;

    LowStockService(ReorderLevelQueries store, StockQueries stock, ReorderLevelMapper mapper) {
        this.mapper = mapper;
        this.store = store;
        this.stock = stock;
    }

    @Transactional(readOnly = true)
    public LowStockPageResponse list(String q, UUID branchId, LowStockView view, int page, int size) {
        UUID tenantId = TenantContext.requireTenantId();
        String search = StockService.search(q);
        if (branchId != null && !stock.branchExists(tenantId, branchId)) {
            throw new MarunthagamException(ErrorKind.NOT_FOUND, "INVENTORY_BRANCH_NOT_FOUND", "This branch doesn't exist.");
        }
        Counts counts = store.counts(tenantId, branchId, search);
        long total = store.countRows(tenantId, branchId, search, view);
        long offset = (long) page * size; // long maths: page * size from the query string must not wrap
        List<LowStockLineResponse> rows = offset >= total ? List.of()
                : store.rows(tenantId, branchId, search, view, (int) offset, size).stream()
                        .map(this::line).toList();
        return new LowStockPageResponse(rows, page, size, total, StockService.pages(total, size),
                mapper.toSummary(counts));
    }

    private LowStockLineResponse line(LowRow r) {
        LowStockState state = ReorderRules.state(r.onHand(), r.minQty());
        return mapper.toLow(r, ReorderRules.suggestedOrderQty(state, r.onHand(), r.maxQty(), r.reorderQty()), state);
    }
}
