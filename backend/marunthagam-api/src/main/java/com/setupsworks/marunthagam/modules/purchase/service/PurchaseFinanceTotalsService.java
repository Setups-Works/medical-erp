package com.setupsworks.marunthagam.modules.purchase.service;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Map;
import java.util.UUID;

import com.setupsworks.marunthagam.common.money.GstSetOff;
import com.setupsworks.marunthagam.modules.purchase.api.PurchaseFinanceTotals;
import com.setupsworks.marunthagam.modules.purchase.repository.PurchaseHistoryRepository;
import com.setupsworks.marunthagam.modules.purchase.repository.PurchaseScope;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** {@link PurchaseFinanceTotals} over posted purchase invoices. No permission check: the caller's module does that. */
@Service
class PurchaseFinanceTotalsService implements PurchaseFinanceTotals {

    private final PurchaseHistoryRepository purchases;

    PurchaseFinanceTotalsService(PurchaseHistoryRepository purchases) {
        this.purchases = purchases;
    }

    @Override
    @Transactional(readOnly = true)
    public Totals totals(UUID tenantId, LocalDate from, LocalDate to) {
        return totals(tenantId, null, from, to);
    }

    @Override
    @Transactional(readOnly = true)
    public Totals totals(UUID tenantId, UUID branchId, LocalDate from, LocalDate to) {
        var sum = purchases.sumTax(PurchaseScope.posted(tenantId, null, branchId, from, to));
        return new Totals(sum.getGrandTotal(), sum.getCgst().add(sum.getSgst()).add(sum.getIgst()).add(sum.getCess()));
    }

    @Override
    @Transactional(readOnly = true)
    public Map<GstSetOff.Head, BigDecimal> taxByHead(UUID tenantId, LocalDate from, LocalDate to) {
        var sum = purchases.sumTax(PurchaseScope.posted(tenantId, null, null, from, to));
        return Map.of(GstSetOff.Head.IGST, sum.getIgst(), GstSetOff.Head.CGST, sum.getCgst(), GstSetOff.Head.SGST,
                sum.getSgst(), GstSetOff.Head.CESS, sum.getCess());
    }
}
