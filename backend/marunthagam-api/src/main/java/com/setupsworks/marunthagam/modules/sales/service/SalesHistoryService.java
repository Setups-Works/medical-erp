package com.setupsworks.marunthagam.modules.sales.service;

import java.util.List;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.sales.api.SalesHistory;
import com.setupsworks.marunthagam.modules.sales.repository.SalesReportQueries;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** {@link SalesHistory} over {@link SalesReportQueries}. No permission check: the caller's module does that. */
@Service
class SalesHistoryService implements SalesHistory {

    private final SalesReportQueries queries;

    SalesHistoryService(SalesReportQueries queries) {
        this.queries = queries;
    }

    @Override
    @Transactional(readOnly = true)
    public List<ItemSalesRow> itemSales(UUID tenantId, ItemFilter filter, int offset, int limit) {
        return queries.itemSales(tenantId, filter, offset, limit);
    }

    @Override
    @Transactional(readOnly = true)
    public long itemSalesCount(UUID tenantId, ItemFilter filter) {
        return queries.itemSalesCount(tenantId, filter);
    }
}
