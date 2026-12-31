package com.setupsworks.marunthagam.modules.payment.service;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;

import com.setupsworks.marunthagam.common.money.Decimals;
import com.setupsworks.marunthagam.modules.payment.api.CustomerReceiptTotals;
import com.setupsworks.marunthagam.modules.payment.repository.CustomerReceiptRepository;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** {@link CustomerReceiptTotals} over the recorded receipts, reversed ones left out. */
@Service
class CustomerReceiptTotalsService implements CustomerReceiptTotals {

    private final CustomerReceiptRepository receipts;

    CustomerReceiptTotalsService(CustomerReceiptRepository receipts) {
        this.receipts = receipts;
    }

    @Override
    @Transactional(readOnly = true)
    public BigDecimal received(UUID tenantId, LocalDate from, LocalDate to) {
        return Decimals.orZero(receipts.sumReceived(tenantId, from, to));
    }

    @Override
    @Transactional(readOnly = true)
    public BigDecimal received(UUID tenantId, UUID branchId, LocalDate from, LocalDate to) {
        return branchId == null ? received(tenantId, from, to)
                : Decimals.orZero(receipts.sumReceivedAt(tenantId, branchId, from, to));
    }
}
