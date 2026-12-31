package com.setupsworks.marunthagam.modules.catalog.service;

import java.util.UUID;

import com.setupsworks.marunthagam.modules.catalog.dto.response.ItemSearchResponse;
import com.setupsworks.marunthagam.modules.catalog.mapper.ItemMapper;
import com.setupsworks.marunthagam.modules.catalog.repository.BarcodeRepository;
import com.setupsworks.marunthagam.modules.catalog.repository.ItemRepository;
import com.setupsworks.marunthagam.modules.catalog.repository.ItemSpecifications;
import com.setupsworks.marunthagam.security.TenantContext;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Type-ahead medicine search for pickers and the counter. Read only; the controller checks the permission. */
@Service
public class ItemSearchService {

    private final ItemRepository items;
    private final BarcodeRepository barcodes;
    private final ItemMapper mapper;

    ItemSearchService(ItemRepository items, BarcodeRepository barcodes, ItemMapper mapper) {
        this.items = items;
        this.barcodes = barcodes;
        this.mapper = mapper;
    }

    @Transactional(readOnly = true)
    public ItemSearchResponse search(String q, int limit) {
        String text = ItemTexts.search(q);
        if (text == null) {
            throw ItemTexts.searchTooShort();
        }
        UUID tenantId = TenantContext.requireTenantId();
        UUID scanned = barcodes.findByCode(tenantId, text).map(b -> b.getItem().getId()).orElse(null);
        return new ItemSearchResponse(items.findRange(ItemSpecifications.typeAhead(tenantId, text, scanned), 0, limit)
                .stream().map(i -> mapper.toHit(i, i.getId().equals(scanned))).toList());
    }
}
