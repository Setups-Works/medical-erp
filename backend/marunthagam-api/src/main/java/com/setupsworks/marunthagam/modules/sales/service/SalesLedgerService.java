package com.setupsworks.marunthagam.modules.sales.service;

import java.util.List;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.sales.api.SalesLedgerSource;
import com.setupsworks.marunthagam.modules.sales.repository.SalesLedgerQueries;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** {@link SalesLedgerSource} over {@link SalesLedgerQueries}. No permission check: the caller's module does that. */
@Service
class SalesLedgerService implements SalesLedgerSource {

    private final SalesLedgerQueries queries;

    SalesLedgerService(SalesLedgerQueries queries) {
        this.queries = queries;
    }

    @Override
    @Transactional(readOnly = true)
    public List<LedgerInvoice> postedInvoices(UUID tenantId, UUID customerId) {
        return queries.postedInvoices(tenantId, customerId);
    }

    @Override
    @Transactional(readOnly = true)
    public java.util.Map<UUID, List<LedgerInvoice>> postedInvoicesOf(UUID tenantId, java.util.Collection<UUID> customerIds) {
        return queries.postedInvoicesOf(tenantId, customerIds);
    }
}
