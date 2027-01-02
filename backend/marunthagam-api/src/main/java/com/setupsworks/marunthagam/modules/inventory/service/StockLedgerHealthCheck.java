package com.setupsworks.marunthagam.modules.inventory.service;

import java.util.List;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.inventory.repository.StockHealthQueries.Drift;
import com.setupsworks.marunthagam.modules.inventory.repository.StockHealthQueries;
import com.setupsworks.marunthagam.modules.tenancy.api.DataHealthCheck;

import org.springframework.stereotype.Component;

/** Stock differs from the ledger (ADM-14). Read only. */
@Component
class StockLedgerHealthCheck implements DataHealthCheck {

    private final StockHealthQueries store;

    StockLedgerHealthCheck(StockHealthQueries store) {
        this.store = store;
    }

    @Override
    public String code() {
        return "STOCK_LEDGER";
    }

    @Override
    public String title() {
        return "Stock differs from the ledger";
    }

    @Override
    public int order() {
        return 10;
    }

    @Override
    public Found run(UUID tenantId, int limit) {
        List<Drift> rows = store.drifts(tenantId, limit);
        return new Found(rows.isEmpty() ? 0 : rows.getFirst().total(), rows.stream()
                .map(r -> new Finding(r.itemName() + " · " + r.batchNo(), "Stock " + r.balance().toPlainString() + ", ledger " + r.ledger().toPlainString(), "/inventory/reconciliation/")).toList());
    }
}
