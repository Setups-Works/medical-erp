package com.setupsworks.marunthagam.modules.purchase.service;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.purchase.api.PurchaseHistory;
import com.setupsworks.marunthagam.modules.purchase.mapper.PurchaseHistoryMapper;
import com.setupsworks.marunthagam.modules.purchase.repository.PurchaseHistoryRepository;
import com.setupsworks.marunthagam.modules.purchase.repository.PurchaseScope;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** {@link PurchaseHistory} over {@link PurchaseHistoryRepository}. No permission check: the caller's module does that. */
@Service
class PurchaseHistoryService implements PurchaseHistory {

    private final PurchaseHistoryRepository purchases;
    private final PurchaseHistoryMapper mapper;

    PurchaseHistoryService(PurchaseHistoryRepository purchases, PurchaseHistoryMapper mapper) {
        this.purchases = purchases;
        this.mapper = mapper;
    }

    @Override
    @Transactional(readOnly = true)
    public Totals totals(UUID tenantId, UUID supplierId, LocalDate from, LocalDate to) {
        return mapper.toTotals(purchases.sumInvoices(PurchaseScope.posted(tenantId, supplierId, null, from, to)));
    }

    @Override
    @Transactional(readOnly = true)
    public List<PurchaseInvoiceRow> invoices(UUID tenantId, UUID supplierId, LocalDate from, LocalDate to, String status,
            int offset, int limit) {
        return purchases.findInvoices(PurchaseScope.of(tenantId, supplierId, null, from, to, status, null), offset, limit)
                .stream().map(mapper::toSupplierInvoice).toList();
    }

    @Override
    @Transactional(readOnly = true)
    public long countInvoices(UUID tenantId, UUID supplierId, LocalDate from, LocalDate to, String status) {
        return purchases.countInvoices(PurchaseScope.of(tenantId, supplierId, null, from, to, status, null));
    }

    @Override
    @Transactional(readOnly = true)
    public List<PurchaseItemRow> items(UUID tenantId, UUID supplierId, LocalDate from, LocalDate to, int offset, int limit) {
        return purchases.findItems(PurchaseScope.posted(tenantId, supplierId, null, from, to), offset, limit).stream()
                .map(mapper::toSupplierItem).toList();
    }

    @Override
    @Transactional(readOnly = true)
    public long countItems(UUID tenantId, UUID supplierId, LocalDate from, LocalDate to) {
        return purchases.countItems(PurchaseScope.posted(tenantId, supplierId, null, from, to));
    }

    @Override
    @Transactional(readOnly = true)
    public Totals registerTotals(UUID tenantId, RegisterFilter filter) {
        return mapper.toTotals(purchases.sumInvoices(scope(tenantId, filter)));
    }

    @Override
    @Transactional(readOnly = true)
    public long registerCount(UUID tenantId, RegisterFilter filter) {
        return purchases.countInvoices(scope(tenantId, filter));
    }

    @Override
    @Transactional(readOnly = true)
    public List<RegisterRow> register(UUID tenantId, RegisterFilter filter, int offset, int limit) {
        return purchases.findInvoices(scope(tenantId, filter), offset, limit).stream().map(mapper::toRegister).toList();
    }

    @Override
    @Transactional(readOnly = true)
    public List<ItemTotalRow> itemTotals(UUID tenantId, RegisterFilter filter, int offset, int limit) {
        return purchases.findItems(scope(tenantId, filter), offset, limit).stream().map(mapper::toItemTotal).toList();
    }

    @Override
    @Transactional(readOnly = true)
    public long itemTotalsCount(UUID tenantId, RegisterFilter filter) {
        return purchases.countItems(scope(tenantId, filter));
    }

    @Override
    @Transactional(readOnly = true)
    public List<SupplierTotalRow> supplierTotals(UUID tenantId, RegisterFilter filter, int offset, int limit) {
        return purchases.findSuppliers(scope(tenantId, filter), offset, limit).stream().map(mapper::toSupplierTotal).toList();
    }

    @Override
    @Transactional(readOnly = true)
    public long supplierTotalsCount(UUID tenantId, RegisterFilter filter) {
        return purchases.countSuppliers(scope(tenantId, filter));
    }

    private static PurchaseScope scope(UUID tenantId, RegisterFilter f) {
        return PurchaseScope.of(tenantId, f.supplierId(), f.branchId(), f.from(), f.to(), f.status(), f.q());
    }
}
