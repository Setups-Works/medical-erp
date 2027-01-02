package com.setupsworks.marunthagam.modules.inventory.service;

import java.time.LocalDate;
import java.util.Map;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.inventory.api.ReorderFacts;
import com.setupsworks.marunthagam.modules.inventory.repository.ReorderLevelQueries;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** {@link ReorderFacts} over the stock ledger and the reorder levels. */
@Service
class ReorderFactsService implements ReorderFacts {

    private final ReorderLevelQueries store;

    ReorderFactsService(ReorderLevelQueries store) {
        this.store = store;
    }

    @Override
    @Transactional(readOnly = true)
    public Map<UUID, ItemStock> stockAndLevels(UUID tenantId, UUID branchId, LocalDate today) {
        return store.stockAndLevels(tenantId, branchId, today);
    }
}
