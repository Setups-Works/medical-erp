package com.setupsworks.marunthagam.modules.payment.service;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;

import com.setupsworks.marunthagam.modules.payment.api.SupplierPaymentLedgerSource;
import com.setupsworks.marunthagam.modules.payment.repository.SupplierPaymentAllocationRepository;
import com.setupsworks.marunthagam.modules.payment.repository.SupplierPaymentRepository;
import com.setupsworks.marunthagam.modules.tenancy.api.BranchDirectory;
import com.setupsworks.marunthagam.modules.tenancy.api.BranchDirectory.BranchSummary;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** {@link SupplierPaymentLedgerSource} over the recorded payments. No permission check: the caller's module does that. */
@Service
class SupplierPaymentLedgerService implements SupplierPaymentLedgerSource {

    private final SupplierPaymentRepository payments;
    private final SupplierPaymentAllocationRepository allocations;
    private final BranchDirectory branches;
    private final SupplierPaymentProperties properties;

    SupplierPaymentLedgerService(SupplierPaymentRepository payments, SupplierPaymentAllocationRepository allocations,
            BranchDirectory branches, SupplierPaymentProperties properties) {
        this.payments = payments;
        this.allocations = allocations;
        this.branches = branches;
        this.properties = properties;
    }

    @Override
    @Transactional(readOnly = true)
    public List<LedgerPayment> countedPayments(UUID tenantId, UUID supplierId) {
        var counted = payments.findCounted(tenantId, List.of(supplierId), properties.countPdcBeforeClearance());
        if (counted.isEmpty()) {
            return List.of();
        }
        var allocated = allocations.byDocument(tenantId, List.of(supplierId));
        Map<UUID, String> branchNames = branches.branches(tenantId).stream()
                .collect(Collectors.toMap(BranchSummary::id, BranchSummary::name));
        return counted.stream().map(p -> new LedgerPayment(p.getId(), p.getDocNo(), p.getDocDate(), p.getBranchId(),
                branchNames.get(p.getBranchId()), p.getAmount(), allocated.getOrDefault(p.getId(), Map.of()))).toList();
    }
}
