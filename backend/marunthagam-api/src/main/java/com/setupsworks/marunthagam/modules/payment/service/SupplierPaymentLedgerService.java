package com.setupsworks.marunthagam.modules.payment.service;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.payment.api.SupplierPaymentLedgerSource;
import com.setupsworks.marunthagam.modules.payment.repository.SupplierPaymentStore;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** {@link SupplierPaymentLedgerSource} over {@link SupplierPaymentStore}. No permission check: the caller's module does that. */
@Service
class SupplierPaymentLedgerService implements SupplierPaymentLedgerSource {

    private final SupplierPaymentStore store;
    private final SupplierPaymentProperties properties;

    SupplierPaymentLedgerService(SupplierPaymentStore store, SupplierPaymentProperties properties) {
        this.store = store;
        this.properties = properties;
    }

    @Override
    @Transactional(readOnly = true)
    public List<LedgerPayment> countedPayments(UUID tenantId, UUID supplierId) {
        var allocations = store.allocationsOfSupplier(tenantId, supplierId);
        return store.notReversed(tenantId, supplierId, properties.countPdcBeforeClearance()).stream()
                .map(p -> new LedgerPayment(p.id(), p.docNo(), p.paymentDate(), p.branchId(), p.branchName(),
                        p.amount(), allocations.getOrDefault(p.id(), Map.of())))
                .toList();
    }
}
