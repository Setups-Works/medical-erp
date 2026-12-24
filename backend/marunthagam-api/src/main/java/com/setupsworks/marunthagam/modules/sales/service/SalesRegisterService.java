package com.setupsworks.marunthagam.modules.sales.service;

import java.util.List;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.sales.api.SalesRegister;
import com.setupsworks.marunthagam.modules.sales.repository.SalesRegisterQueries;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** {@link SalesRegister} over {@link SalesRegisterQueries}. No permission check: the caller's module does that. */
@Service
@Transactional(readOnly = true)
class SalesRegisterService implements SalesRegister {

    private final SalesRegisterQueries queries;

    SalesRegisterService(SalesRegisterQueries queries) {
        this.queries = queries;
    }

    @Override
    public List<GroupRow> groups(UUID tenantId, Grouping by, Filter filter, int offset, int limit) {
        return queries.groups(tenantId, by, filter, offset, limit);
    }

    @Override
    public long groupCount(UUID tenantId, Grouping by, Filter filter) {
        return queries.groupCount(tenantId, by, filter);
    }

    @Override
    public List<BillRow> bills(UUID tenantId, Filter filter, int offset, int limit) {
        return queries.bills(tenantId, filter, offset, limit);
    }

    @Override
    public long billCount(UUID tenantId, Filter filter) {
        return queries.billCount(tenantId, filter);
    }

    @Override
    public List<ShiftRow> shifts(UUID tenantId, Filter filter, int offset, int limit) {
        return queries.shifts(tenantId, filter, offset, limit);
    }

    @Override
    public long shiftCount(UUID tenantId, Filter filter) {
        return queries.shiftCount(tenantId, filter);
    }
}
