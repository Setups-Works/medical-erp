package com.setupsworks.marunthagam.modules.purchase.service;

import java.util.List;
import java.util.UUID;

import com.setupsworks.marunthagam.common.exit.ErasureTask;
import com.setupsworks.marunthagam.modules.purchase.repository.PurchaseHistoryRepository;

import org.springframework.stereotype.Component;

/** Nothing is deleted here: purchase bills are kept by law (PLT-37). */
@Component
class PurchaseErasureTask implements ErasureTask {

    private final PurchaseHistoryRepository purchases;

    PurchaseErasureTask(PurchaseHistoryRepository purchases) {
        this.purchases = purchases;
    }

    @Override
    public String code() {
        return "PURCHASE_DOCUMENTS";
    }

    @Override
    public String label() {
        return "Purchase bills";
    }

    @Override
    public boolean erases() {
        return false;
    }

    @Override
    public long erase(UUID tenantId) {
        return 0;
    }

    @Override
    public List<Retained> retained(UUID tenantId) {
        var kept = purchases.countKept(tenantId);
        return kept.getCount() == 0 ? List.of()
                : List.of(new Retained("GST_RECORDS", "Purchase bills", kept.getCount(), kept.getNewest()));
    }
}
