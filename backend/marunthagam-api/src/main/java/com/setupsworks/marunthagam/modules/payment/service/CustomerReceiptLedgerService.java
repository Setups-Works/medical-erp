package com.setupsworks.marunthagam.modules.payment.service;

import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;

import com.setupsworks.marunthagam.modules.payment.api.CustomerReceiptLedgerSource;
import com.setupsworks.marunthagam.modules.payment.repository.CustomerReceiptAllocationRepository;
import com.setupsworks.marunthagam.modules.payment.repository.CustomerReceiptRepository;
import com.setupsworks.marunthagam.modules.tenancy.api.BranchDirectory;
import com.setupsworks.marunthagam.modules.tenancy.api.BranchDirectory.BranchSummary;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** {@link CustomerReceiptLedgerSource} over the recorded receipts. No permission check: the caller does that. */
@Service
class CustomerReceiptLedgerService implements CustomerReceiptLedgerSource {

    private final CustomerReceiptRepository receipts;
    private final CustomerReceiptAllocationRepository allocations;
    private final BranchDirectory branches;
    private final SupplierPaymentProperties properties;

    CustomerReceiptLedgerService(CustomerReceiptRepository receipts, CustomerReceiptAllocationRepository allocations,
            BranchDirectory branches, SupplierPaymentProperties properties) {
        this.receipts = receipts;
        this.allocations = allocations;
        this.branches = branches;
        this.properties = properties;
    }

    @Override
    @Transactional(readOnly = true)
    public List<LedgerReceipt> countedReceipts(UUID tenantId, Collection<UUID> customerIds) {
        if (customerIds.isEmpty()) {
            return List.of();
        }
        var counted = receipts.findCounted(tenantId, customerIds, properties.countPdcBeforeClearance());
        if (counted.isEmpty()) {
            return List.of();
        }
        var allocated = allocations.byDocument(tenantId, customerIds);
        Map<UUID, String> branchNames = branches.branches(tenantId).stream()
                .collect(Collectors.toMap(BranchSummary::id, BranchSummary::name));
        return counted.stream().map(r -> new LedgerReceipt(r.getId(), r.getPartyId(), r.getDocNo(), r.getDocDate(),
                r.getBranchId(), branchNames.get(r.getBranchId()), r.getAmount(),
                allocated.getOrDefault(r.getId(), Map.of()))).toList();
    }
}
