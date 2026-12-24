package com.setupsworks.marunthagam.modules.sales.service;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.sales.api.SalesFinanceTotals;
import com.setupsworks.marunthagam.modules.sales.repository.SalesFinanceQueries;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** {@link SalesFinanceTotals} over {@code sales_invoice}. */
@Service
class SalesFinanceTotalsService implements SalesFinanceTotals {

    private final SalesFinanceQueries queries;

    SalesFinanceTotalsService(SalesFinanceQueries queries) {
        this.queries = queries;
    }

    @Override
    @Transactional(readOnly = true)
    public Totals totals(UUID tenantId, UUID branchId, LocalDate from, LocalDate to) {
        return queries.totals(tenantId, branchId, from, to);
    }

    @Override
    @Transactional(readOnly = true)
    public List<ModeTotal> byPaymentMode(UUID tenantId, UUID branchId, LocalDate from, LocalDate to) {
        return queries.byPaymentMode(tenantId, branchId, from, to);
    }

    @Override
    @Transactional(readOnly = true)
    public DayFigures dayFigures(UUID tenantId, UUID branchId, LocalDate from, LocalDate to) {
        return queries.dayFigures(tenantId, branchId, from, to);
    }

    @Override
    @Transactional(readOnly = true)
    public Totals totals(UUID tenantId, LocalDate from, LocalDate to) {
        return queries.totals(tenantId, null, from, to);
    }

    @Override
    @Transactional(readOnly = true)
    public List<ModeTotal> byPaymentMode(UUID tenantId, LocalDate from, LocalDate to) {
        return queries.byPaymentMode(tenantId, null, from, to);
    }

    @Override
    @Transactional(readOnly = true)
    public DayFigures dayFigures(UUID tenantId, LocalDate from, LocalDate to) {
        return queries.dayFigures(tenantId, null, from, to);
    }

    @Override
    @Transactional(readOnly = true)
    public java.util.Map<com.setupsworks.marunthagam.common.money.GstSetOff.Head, java.math.BigDecimal> taxByHead(UUID tenantId,
            LocalDate from, LocalDate to) {
        return queries.taxByHead(tenantId, from, to);
    }
}
