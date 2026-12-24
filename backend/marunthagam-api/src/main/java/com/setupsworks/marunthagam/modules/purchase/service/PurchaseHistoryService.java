package com.setupsworks.marunthagam.modules.purchase.service;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.purchase.api.PurchaseHistory;
import com.setupsworks.marunthagam.modules.purchase.repository.PurchaseQueries;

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

    @Override
    @Transactional(readOnly = true)
    public Totals registerTotals(UUID tenantId, RegisterFilter filter) {
        return queries.registerTotals(tenantId, filter);
    }

    @Override
    @Transactional(readOnly = true)
    public long registerCount(UUID tenantId, RegisterFilter filter) {
        return queries.registerCount(tenantId, filter);
    }

    @Override
    @Transactional(readOnly = true)
    public List<RegisterRow> register(UUID tenantId, RegisterFilter filter, int offset, int limit) {
        return queries.register(tenantId, filter, offset, limit);
    }

    @Override
    @Transactional(readOnly = true)
    public List<ItemTotalRow> itemTotals(UUID tenantId, RegisterFilter filter, int offset, int limit) {
        return queries.itemTotals(tenantId, filter, offset, limit);
    }

    @Override
    @Transactional(readOnly = true)
    public long itemTotalsCount(UUID tenantId, RegisterFilter filter) {
        return queries.itemTotalsCount(tenantId, filter);
    }

    @Override
    @Transactional(readOnly = true)
    public List<SupplierTotalRow> supplierTotals(UUID tenantId, RegisterFilter filter, int offset, int limit) {
        return queries.supplierTotals(tenantId, filter, offset, limit);
    }

    @Override
    @Transactional(readOnly = true)
    public long supplierTotalsCount(UUID tenantId, RegisterFilter filter) {
        return queries.supplierTotalsCount(tenantId, filter);
    }
}
