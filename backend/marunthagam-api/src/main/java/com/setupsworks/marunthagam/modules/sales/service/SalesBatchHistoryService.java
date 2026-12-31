package com.setupsworks.marunthagam.modules.sales.service;

import java.util.List;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.sales.api.SalesBatchHistory;
import com.setupsworks.marunthagam.modules.sales.repository.SalesBatchQueries;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** {@link SalesBatchHistory} over {@link SalesBatchQueries}. No permission check: the caller's module does that. */
@Service
class SalesBatchHistoryService implements SalesBatchHistory {

    private final SalesBatchQueries queries;

    SalesBatchHistoryService(SalesBatchQueries queries) {
        this.queries = queries;
    }

    @Override
    @Transactional(readOnly = true)
    public List<BatchSalesRow> batches(UUID tenantId, BatchFilter filter, int offset, int limit) {
        return queries.batches(tenantId, filter, offset, limit);
    }

    @Override
    @Transactional(readOnly = true)
    public long batchesCount(UUID tenantId, BatchFilter filter) {
        return queries.batchesCount(tenantId, filter);
    }

    @Override
    @Transactional(readOnly = true)
    public List<RecipientRow> recipients(UUID tenantId, UUID itemId, String batchNo, BatchFilter filter, int offset,
            int limit) {
        return queries.recipients(tenantId, itemId, batchNo, filter, offset, limit);
    }

    @Override
    @Transactional(readOnly = true)
    public long recipientsCount(UUID tenantId, UUID itemId, String batchNo, BatchFilter filter) {
        return queries.recipientsCount(tenantId, itemId, batchNo, filter);
    }
}
