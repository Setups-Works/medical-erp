package com.setupsworks.marunthagam.modules.reporting.service;

import java.math.BigDecimal;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.purchase.api.SupplierPayables;

import org.springframework.stereotype.Component;

/** Gives the Purchase dashboard the same payables figure as the Financial dashboard. */
@Component
class SupplierPayablesAdapter implements SupplierPayables {

    private final FinanceDashboardService finance;

    SupplierPayablesAdapter(FinanceDashboardService finance) {
        this.finance = finance;
    }

    @Override
    public BigDecimal owed(UUID tenantId) {
        return finance.payables(tenantId);
    }
}
