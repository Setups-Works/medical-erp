package com.setupsworks.marunthagam.modules.catalog.service;

import java.util.List;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.audit.api.AuditEntity;
import com.setupsworks.marunthagam.modules.audit.api.AuditHistory;
import com.setupsworks.marunthagam.modules.catalog.dto.response.ItemHistoryResponse;
import com.setupsworks.marunthagam.modules.catalog.mapper.ItemMapper;
import com.setupsworks.marunthagam.modules.catalog.repository.ItemRepository;
import com.setupsworks.marunthagam.security.TenantContext;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * The change history on Medicine details (/masters/items/[id], CAT-20): who changed which values of one medicine,
 * newest first. The controller asks for {@code catalog.item.view}, not the Audit report's {@code audit.log.view}: this
 * only ever shows one medicine's entries.
 */
@Service
public class ItemHistoryService {

    private final ItemRepository items;
    private final AuditHistory history;
    private final ItemMapper mapper;

    ItemHistoryService(ItemRepository items, AuditHistory history, ItemMapper mapper) {
        this.items = items;
        this.history = history;
        this.mapper = mapper;
    }

    @Transactional(readOnly = true)
    public List<ItemHistoryResponse> history(UUID id, int size) {
        if (!items.existsByTenantIdAndId(TenantContext.requireTenantId(), id)) {
            throw ItemTexts.notFound();
        }
        return history.recent(AuditEntity.ITEM, id, size).stream().map(mapper::toHistory).toList();
    }
}
