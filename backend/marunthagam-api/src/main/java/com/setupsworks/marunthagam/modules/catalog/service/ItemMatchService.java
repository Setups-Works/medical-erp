package com.setupsworks.marunthagam.modules.catalog.service;

import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import org.springframework.stereotype.Service;

import com.setupsworks.marunthagam.modules.catalog.api.ItemMatching;
import com.setupsworks.marunthagam.modules.catalog.repository.ItemMatchStore;

/** {@link ItemMatching}. Adding goes through Add medicine, so its rules, permission and audit apply. */
@Service
class ItemMatchService implements ItemMatching {

    private final ItemMatchStore store;
    private final ItemAddService items;

    ItemMatchService(ItemMatchStore store, ItemAddService items) {
        this.store = store;
        this.items = items;
    }

    @Override
    public Optional<Match> match(UUID tenantId, Foreign f) {
        List<UUID> byCode = store.byBarcode(tenantId, f.barcodes());
        if (!byCode.isEmpty()) {
            return byCode.size() == 1 ? Optional.of(new Match(byCode.get(0), "BARCODE")) : Optional.empty();
        }
        List<UUID> byName = store.byName(tenantId, f.name(), f.packLabel(), f.manufacturerName());
        return byName.size() == 1 ? Optional.of(new Match(byName.get(0), "NAME")) : Optional.empty();
    }

    @Override
    public Map<UUID, List<String>> barcodes(UUID tenantId, Collection<UUID> itemIds) {
        return store.barcodes(tenantId, itemIds);
    }

    @Override
    public UUID add(Foreign f) {
        return items.create(new ItemAddService.NewItem(null, f.name(), null, null, f.genericName(), f.composition(),
                f.manufacturerName(), null, null, null, f.packLabel(), null, null, f.hsnCode(), true, null, null, null,
                null, null, null, null, null, false, null, null, true, true, null, f.barcodes(), false, null, null))
                .item().id();
    }
}
