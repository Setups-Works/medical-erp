package com.setupsworks.meno.modules.inventory.service;

import java.util.Optional;
import java.util.UUID;

import com.setupsworks.meno.modules.inventory.api.ItemRateFacts;
import com.setupsworks.meno.modules.inventory.repository.ItemRateStore;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
class ItemRateFactsService implements ItemRateFacts {

    private final ItemRateStore store;

    ItemRateFactsService(ItemRateStore store) {
        this.store = store;
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<Facts> latest(UUID tenantId, UUID itemId) {
        return store.latest(tenantId, itemId).map(r -> new Facts(r.mrp(), r.cost()));
    }
}
