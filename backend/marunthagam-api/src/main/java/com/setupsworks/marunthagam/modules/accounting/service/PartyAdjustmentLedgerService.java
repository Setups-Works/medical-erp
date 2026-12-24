package com.setupsworks.marunthagam.modules.accounting.service;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.accounting.api.ContraTotals;
import com.setupsworks.marunthagam.modules.accounting.api.PartyAdjustmentLedgerSource;
import com.setupsworks.marunthagam.modules.accounting.repository.PartyAdjustmentStore;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** What the party ledgers read of the contra vouchers and interest notes (PTY-25, PTY-29). Reads only; no permission check. */
@Service
class PartyAdjustmentLedgerService implements PartyAdjustmentLedgerSource, ContraTotals {

    private final PartyAdjustmentStore store;

    PartyAdjustmentLedgerService(PartyAdjustmentStore store) {
        this.store = store;
    }

    @Override
    @Transactional(readOnly = true)
    public List<Posted> forCustomer(UUID tenantId, UUID customerId) {
        return store.posted(tenantId, customerId, true).stream().map(PartyAdjustmentLedgerService::posted).toList();
    }

    @Override
    @Transactional(readOnly = true)
    public java.util.Map<UUID, List<Posted>> forCustomers(UUID tenantId, java.util.Collection<UUID> customerIds) {
        java.util.Map<UUID, List<Posted>> out = new java.util.HashMap<>();
        store.postedOfCustomers(tenantId, customerIds).forEach(e -> out.computeIfAbsent(e.getKey(), k -> new java.util.ArrayList<>())
                .add(posted(e.getValue())));
        return out;
    }

    @Override
    @Transactional(readOnly = true)
    public List<Posted> forSupplier(UUID tenantId, UUID supplierId) {
        return store.posted(tenantId, supplierId, false).stream().map(PartyAdjustmentLedgerService::posted).toList();
    }

    @Override
    @Transactional(readOnly = true)
    public BigDecimal posted(UUID tenantId, UUID customerId) {
        return store.postedTotal(tenantId, customerId, "CONTRA");
    }

    private static Posted posted(PartyAdjustmentStore.PostedRow r) {
        return new Posted(r.id(), r.kind(), r.docNo(), r.docDate(), r.branchId(), r.branchName(), r.amount());
    }
}
