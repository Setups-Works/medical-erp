package com.setupsworks.marunthagam.modules.accounting.service;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;

import com.setupsworks.marunthagam.common.money.Decimals;
import com.setupsworks.marunthagam.modules.accounting.api.ExpenseTotals;
import com.setupsworks.marunthagam.modules.accounting.repository.CashEntryRepository;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
class ExpenseTotalsService implements ExpenseTotals {

    private final CashEntryRepository entries;

    ExpenseTotalsService(CashEntryRepository entries) {
        this.entries = entries;
    }

    @Override
    @Transactional(readOnly = true)
    public BigDecimal expenses(UUID tenantId, LocalDate from, LocalDate to) {
        return Decimals.orZero(entries.sumPeriod(tenantId, "EXPENSE", from, to));
    }
}
