package com.setupsworks.marunthagam.modules.accounting.service;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.accounting.api.ExpenseTotals;
import com.setupsworks.marunthagam.modules.accounting.repository.CashEntryStore;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
class ExpenseTotalsService implements ExpenseTotals {

    private final CashEntryStore store;

    ExpenseTotalsService(CashEntryStore store) {
        this.store = store;
    }

    @Override
    @Transactional(readOnly = true)
    public BigDecimal expenses(UUID tenantId, LocalDate from, LocalDate to) {
        return store.total(tenantId, "EXPENSE", from, to);
    }
}
