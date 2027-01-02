package com.setupsworks.marunthagam.modules.purchase.service;

import java.util.Collection;
import java.util.List;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.purchase.api.PurchaseLedgerSource.InvoiceRef;
import com.setupsworks.marunthagam.modules.purchase.api.PurchaseLedgerSource.LedgerInvoice;
import com.setupsworks.marunthagam.modules.purchase.api.PurchaseLedgerSource;
import com.setupsworks.marunthagam.modules.purchase.mapper.PurchaseHistoryMapper;
import com.setupsworks.marunthagam.modules.purchase.repository.PurchaseHistoryRepository;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** {@link PurchaseLedgerSource} over {@link PurchaseHistoryRepository}. No permission check: the caller's module does that. */
@Service
class PurchaseLedgerService implements PurchaseLedgerSource {

    private final PurchaseHistoryRepository purchases;
    private final PurchaseHistoryMapper mapper;

    PurchaseLedgerService(PurchaseHistoryRepository purchases, PurchaseHistoryMapper mapper) {
        this.purchases = purchases;
        this.mapper = mapper;
    }

    @Override
    @Transactional(readOnly = true)
    public List<LedgerInvoice> postedInvoices(UUID tenantId, UUID supplierId) {
        return purchases.findPosted(tenantId, supplierId).stream().map(mapper::toLedger).toList();
    }

    @Override
    @Transactional(readOnly = true)
    public List<InvoiceRef> invoices(UUID tenantId, Collection<UUID> ids) {
        return ids.isEmpty() ? List.of()
                : purchases.findByTenantIdAndIdIn(tenantId, ids).stream().map(mapper::toRef).toList();
    }
}
