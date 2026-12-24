package com.setupsworks.marunthagam.modules.purchase.service;

import java.util.Collection;
import java.util.List;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.purchase.api.PurchaseLedgerSource;
import com.setupsworks.marunthagam.modules.purchase.repository.PurchaseLedgerQueries;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** {@link PurchaseLedgerSource} over {@link PurchaseLedgerQueries}. No permission check: the caller's module does that. */
@Service
class PurchaseLedgerService implements PurchaseLedgerSource {

    private final PurchaseLedgerQueries queries;

    PurchaseLedgerService(PurchaseLedgerQueries queries) {
        this.queries = queries;
    }

    @Override
    @Transactional(readOnly = true)
    public List<LedgerInvoice> postedInvoices(UUID tenantId, UUID supplierId) {
        return queries.postedInvoices(tenantId, supplierId);
    }

    @Override
    @Transactional(readOnly = true)
    public List<InvoiceRef> invoices(UUID tenantId, Collection<UUID> ids) {
        return ids.isEmpty() ? List.of() : queries.invoices(tenantId, ids);
    }
}
