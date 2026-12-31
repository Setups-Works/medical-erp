package com.setupsworks.marunthagam.modules.catalog.service;

import java.math.BigDecimal;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Stream;

import com.setupsworks.marunthagam.modules.catalog.api.CatalogDiscountCaps;
import com.setupsworks.marunthagam.modules.catalog.repository.ItemRepository;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** The strictest of a medicine's, its category's and its parent category's discount cap, for pricing. */
@Service
class CatalogDiscountCapsService implements CatalogDiscountCaps {

    private final ItemRepository items;

    CatalogDiscountCapsService(ItemRepository items) {
        this.items = items;
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<ItemCaps> forItem(UUID tenantId, UUID itemId) {
        return items.findDiscountCaps(tenantId, itemId)
                .map(c -> new ItemCaps(Stream.of(c.getItemCap(), c.getCategoryCap(), c.getParentCap())
                        .filter(Objects::nonNull).min(BigDecimal::compareTo).orElse(null)));
    }
}
