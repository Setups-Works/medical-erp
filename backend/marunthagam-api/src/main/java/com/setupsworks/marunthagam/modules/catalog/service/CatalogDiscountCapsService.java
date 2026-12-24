package com.setupsworks.marunthagam.modules.catalog.service;

import java.util.Optional;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.catalog.api.CatalogDiscountCaps;
import com.setupsworks.marunthagam.modules.catalog.api.CatalogDiscountCaps.ItemCaps;
import com.setupsworks.marunthagam.modules.catalog.repository.ItemDefaultsStore;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Tenant-scoped item and category discount caps exposed to pricing. */
@Service
class CatalogDiscountCapsService implements CatalogDiscountCaps {

    private final ItemDefaultsStore defaults;

    CatalogDiscountCapsService(ItemDefaultsStore defaults) {
        this.defaults = defaults;
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<ItemCaps> forItem(UUID tenantId, UUID itemId) {
        return defaults.discountCaps(tenantId, itemId).map(c -> new ItemCaps(c.maxDiscountPct()));
    }
}
