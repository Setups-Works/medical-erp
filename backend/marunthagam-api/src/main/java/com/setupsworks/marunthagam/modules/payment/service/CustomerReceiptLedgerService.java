package com.setupsworks.marunthagam.modules.payment.service;

import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.payment.api.CustomerReceiptLedgerSource;
import com.setupsworks.marunthagam.modules.payment.repository.CustomerReceiptStore;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** {@link CustomerReceiptLedgerSource} over {@link CustomerReceiptStore}. No permission check: the caller does that. */
@Service
class CustomerReceiptLedgerService implements CustomerReceiptLedgerSource {

    private final CustomerReceiptStore store;
    private final SupplierPaymentProperties properties;

    CustomerReceiptLedgerService(CustomerReceiptStore store, SupplierPaymentProperties properties) {
        this.store = store;
        this.properties = properties;
    }

    @Override
    @Transactional(readOnly = true)
    public List<LedgerReceipt> countedReceipts(UUID tenantId, Collection<UUID> customerIds) {
        if (customerIds.isEmpty()) {
            return List.of();
        }
        var allocations = store.allocationsOfCustomers(tenantId, customerIds);
        return store.notReversed(tenantId, customerIds, properties.countPdcBeforeClearance()).stream()
                .map(r -> new LedgerReceipt(r.id(), r.customerId(), r.docNo(), r.receiptDate(), r.branchId(),
                        r.branchName(), r.amount(), allocations.getOrDefault(r.id(), Map.of())))
                .toList();
    }
}
