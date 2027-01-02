package com.setupsworks.marunthagam.modules.inventory.service;

import java.util.List;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.inventory.repository.StockHealthQueries.Negative;
import com.setupsworks.marunthagam.modules.inventory.repository.StockHealthQueries;
import com.setupsworks.marunthagam.modules.tenancy.api.DataHealthCheck;

import org.springframework.stereotype.Component;

/** Batches below zero (ADM-14). Read only. */
@Component
class NegativeBatchHealthCheck implements DataHealthCheck {

    private final StockHealthQueries store;

    NegativeBatchHealthCheck(StockHealthQueries store) {
        this.store = store;
    }

    @Override
    public String code() {
        return "NEGATIVE_BATCH";
    }

    @Override
    public String title() {
        return "Batches below zero";
    }

    @Override
    public int order() {
        return 50;
    }

    @Override
    public Found run(UUID tenantId, int limit) {
        List<Negative> rows = store.negatives(tenantId, limit);
        return new Found(rows.isEmpty() ? 0 : rows.getFirst().total(), rows.stream()
                .map(r -> new Finding(r.itemName() + " · " + r.batchNo(), "Ledger quantity " + r.qty().toPlainString(), "/inventory/reconciliation/")).toList());
    }
}
