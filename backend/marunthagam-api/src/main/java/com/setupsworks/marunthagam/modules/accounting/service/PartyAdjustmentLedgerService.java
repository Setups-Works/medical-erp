package com.setupsworks.marunthagam.modules.accounting.service;

import java.math.BigDecimal;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import java.util.UUID;

import com.setupsworks.marunthagam.common.money.Decimals;
import com.setupsworks.marunthagam.modules.accounting.api.ContraTotals;
import com.setupsworks.marunthagam.modules.accounting.api.PartyAdjustmentLedgerSource.Posted;
import com.setupsworks.marunthagam.modules.accounting.api.PartyAdjustmentLedgerSource;
import com.setupsworks.marunthagam.modules.accounting.domain.PartyAdjustment;
import com.setupsworks.marunthagam.modules.accounting.mapper.PartyAdjustmentMapper;
import com.setupsworks.marunthagam.modules.accounting.repository.PartyAdjustmentRepository;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** What the party ledgers read of the contra vouchers and interest notes (PTY-25, PTY-29). Reads only; no permission check. */
@Service
class PartyAdjustmentLedgerService implements PartyAdjustmentLedgerSource, ContraTotals {

    private final PartyAdjustmentRepository adjustments;
    private final DocumentNumbers numbers;
    private final PartyAdjustmentMapper mapper;

    PartyAdjustmentLedgerService(PartyAdjustmentRepository adjustments, DocumentNumbers numbers,
            PartyAdjustmentMapper mapper) {
        this.adjustments = adjustments;
        this.numbers = numbers;
        this.mapper = mapper;
    }

    @Override
    @Transactional(readOnly = true)
    public List<Posted> forCustomer(UUID tenantId, UUID customerId) {
        return posted(tenantId, adjustments.findPostedOfCustomers(tenantId, List.of(customerId)));
    }

    @Override
    @Transactional(readOnly = true)
    public Map<UUID, List<Posted>> forCustomers(UUID tenantId, Collection<UUID> customerIds) {
        if (customerIds.isEmpty()) {
            return Map.of();
        }
        Map<UUID, List<PartyAdjustment>> byCustomer = adjustments.findPostedOfCustomers(tenantId, customerIds).stream()
                .collect(Collectors.groupingBy(PartyAdjustment::getCustomerId));
        Map<UUID, String> branches = byCustomer.isEmpty() ? Map.of() : numbers.branchNames(tenantId);
        return byCustomer.entrySet().stream().collect(Collectors.toMap(Map.Entry::getKey, e -> e.getValue().stream()
                .map(a -> mapper.toPosted(a, branches.get(a.getBranchId()))).toList()));
    }

    @Override
    @Transactional(readOnly = true)
    public List<Posted> forSupplier(UUID tenantId, UUID supplierId) {
        return posted(tenantId, adjustments.findPostedOfSupplier(tenantId, supplierId));
    }

    @Override
    @Transactional(readOnly = true)
    public BigDecimal posted(UUID tenantId, UUID customerId) {
        return Decimals.orZero(adjustments.sumPosted(tenantId, customerId, PartyAdjustment.CONTRA));
    }

    private List<Posted> posted(UUID tenantId, List<PartyAdjustment> documents) {
        if (documents.isEmpty()) {
            return List.of();
        }
        Map<UUID, String> branches = numbers.branchNames(tenantId);
        return documents.stream().map(a -> mapper.toPosted(a, branches.get(a.getBranchId()))).toList();
    }
}
