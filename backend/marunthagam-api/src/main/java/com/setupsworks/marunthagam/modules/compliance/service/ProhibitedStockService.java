package com.setupsworks.marunthagam.modules.compliance.service;

import java.util.Collection;
import java.util.List;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.compliance.repository.BannedDrugStore;
import com.setupsworks.marunthagam.modules.inventory.api.ProhibitedStock;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** The banned and recalled list as billing, wholesale and purchase see it. Read only. */
@Service
class ProhibitedStockService implements ProhibitedStock {

    private final BannedDrugStore store;

    ProhibitedStockService(BannedDrugStore store) {
        this.store = store;
    }

    @Override
    @Transactional(readOnly = true)
    public List<Entry> active(UUID tenantId, Collection<UUID> itemIds) {
        return store.activeForItems(tenantId, itemIds).stream()
                .map(r -> new Entry(r.itemId(), r.itemName(), r.batchNo(), r.kind(), r.referenceNo())).toList();
    }
}
