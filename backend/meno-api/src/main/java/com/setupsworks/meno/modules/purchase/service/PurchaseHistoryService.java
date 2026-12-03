package com.setupsworks.meno.modules.purchase.service;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import com.setupsworks.meno.modules.purchase.api.PurchaseHistory;
import com.setupsworks.meno.modules.purchase.repository.PurchaseQueries;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** {@link PurchaseHistory} over {@link PurchaseQueries}. No permission check: the caller's module does that. */
@Service
class PurchaseHistoryService implements PurchaseHistory {

    private final PurchaseQueries queries;

    PurchaseHistoryService(PurchaseQueries queries) {
        this.queries = queries;
    }

    @Override
    @Transactional(readOnly = true)
    public Totals totals(UUID tenantId, UUID supplierId, LocalDate from, LocalDate to) {
        return queries.totals(tenantId, supplierId, from, to);
    }

    @Override
    @Transactional(readOnly = true)
    public List<PurchaseInvoiceRow> invoices(UUID tenantId, UUID supplierId, LocalDate from, LocalDate to, String status,
            int offset, int limit) {
        return queries.invoices(tenantId, supplierId, from, to, status, offset, limit);
    }

    @Override
    @Transactional(readOnly = true)
    public long countInvoices(UUID tenantId, UUID supplierId, LocalDate from, LocalDate to, String status) {
        return queries.countInvoices(tenantId, supplierId, from, to, status);
    }

    @Override
    @Transactional(readOnly = true)
    public List<PurchaseItemRow> items(UUID tenantId, UUID supplierId, LocalDate from, LocalDate to, int offset, int limit) {
        return queries.items(tenantId, supplierId, from, to, offset, limit);
    }

    @Override
    @Transactional(readOnly = true)
    public long countItems(UUID tenantId, UUID supplierId, LocalDate from, LocalDate to) {
        return queries.countItems(tenantId, supplierId, from, to);
    }
}
