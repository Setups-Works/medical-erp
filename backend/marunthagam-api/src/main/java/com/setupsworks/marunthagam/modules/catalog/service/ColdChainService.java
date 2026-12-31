package com.setupsworks.marunthagam.modules.catalog.service;

import java.util.UUID;

import com.setupsworks.marunthagam.common.persistence.Paging;
import com.setupsworks.marunthagam.modules.catalog.domain.Item;
import com.setupsworks.marunthagam.modules.catalog.dto.response.ColdChainPageResponse;
import com.setupsworks.marunthagam.modules.catalog.mapper.ItemMapper;
import com.setupsworks.marunthagam.modules.catalog.repository.ItemRepository;
import com.setupsworks.marunthagam.modules.catalog.repository.ItemSpecifications;
import com.setupsworks.marunthagam.security.TenantContext;

import org.springframework.data.domain.Page;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * The storage report for cold-chain medicines (INV-14): which medicines need a cold-chain storage condition and the
 * temperature range each must be kept in. Read only, so it writes nothing and is not audited; the controller checks the
 * permission. Stock on hand and goods-receipt checks come with the inventory and purchase reports.
 */
@Service
public class ColdChainService {

    private final ItemRepository items;
    private final ItemMapper mapper;

    ColdChainService(ItemRepository items, ItemMapper mapper) {
        this.items = items;
        this.mapper = mapper;
    }

    @Transactional(readOnly = true)
    public ColdChainPageResponse list(String q, UUID storageConditionId, boolean includeInactive, int page, int size) {
        Page<Item> found = items.findAll(ItemSpecifications.coldChain(TenantContext.requireTenantId(),
                ItemTexts.text(q), storageConditionId, includeInactive), Paging.at(page, size));
        return new ColdChainPageResponse(found.getContent().stream().map(mapper::toColdChain).toList(), page, size,
                found.getTotalElements(), found.getTotalPages());
    }
}
