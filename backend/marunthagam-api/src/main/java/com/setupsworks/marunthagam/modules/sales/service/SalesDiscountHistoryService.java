package com.setupsworks.marunthagam.modules.sales.service;

import java.util.List;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.sales.api.SalesDiscountHistory;
import com.setupsworks.marunthagam.modules.sales.repository.SalesDiscountQueries;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** {@link SalesDiscountHistory} over {@link SalesDiscountQueries}. No permission check: the caller's module does that. */
@Service
class SalesDiscountHistoryService implements SalesDiscountHistory {

    private final SalesDiscountQueries queries;

    SalesDiscountHistoryService(SalesDiscountQueries queries) {
        this.queries = queries;
    }

    @Override
    @Transactional(readOnly = true)
    public List<ItemDiscountRow> byItem(UUID tenantId, DiscountFilter filter, int offset, int limit) {
        return queries.byItem(tenantId, filter, offset, limit);
    }

    @Override
    @Transactional(readOnly = true)
    public long byItemCount(UUID tenantId, DiscountFilter filter) {
        return queries.byItemCount(tenantId, filter);
    }

    @Override
    @Transactional(readOnly = true)
    public List<UserDiscountRow> byUser(UUID tenantId, DiscountFilter filter, int offset, int limit) {
        return queries.byUser(tenantId, filter, offset, limit);
    }

    @Override
    @Transactional(readOnly = true)
    public long byUserCount(UUID tenantId, DiscountFilter filter) {
        return queries.byUserCount(tenantId, filter);
    }
}
