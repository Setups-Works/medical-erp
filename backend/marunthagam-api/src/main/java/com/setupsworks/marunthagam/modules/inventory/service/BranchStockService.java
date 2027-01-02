package com.setupsworks.marunthagam.modules.inventory.service;

import java.time.Clock;
import java.time.LocalDate;
import java.util.Collection;
import java.util.Map;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.inventory.api.BranchStock;
import com.setupsworks.marunthagam.modules.inventory.domain.StockRules;
import com.setupsworks.marunthagam.modules.inventory.repository.BranchStockQueries;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** {@link BranchStock} over the stock ledger. */
@Service
class BranchStockService implements BranchStock {

    private final BranchStockQueries store;
    private final InventoryProperties properties;
    private final Clock clock;

    BranchStockService(BranchStockQueries store, InventoryProperties properties, Clock clock) {
        this.store = store;
        this.properties = properties;
        this.clock = clock;
    }

    @Override
    public int nearExpiryDays() {
        return properties.nearExpiryDays();
    }

    @Override
    @Transactional(readOnly = true)
    public Map<UUID, Figures> byBranch(UUID tenantId) {
        LocalDate today = StockRules.today(clock);
        return store.byBranch(tenantId, today, StockRules.nearExpiryLimit(today, properties.nearExpiryDays()));
    }

    @Override
    @Transactional(readOnly = true)
    public Map<UUID, SaleCost> saleCosts(UUID tenantId, Collection<UUID> invoiceIds) {
        return invoiceIds.isEmpty() ? Map.of() : store.saleCosts(tenantId, invoiceIds);
    }
}
