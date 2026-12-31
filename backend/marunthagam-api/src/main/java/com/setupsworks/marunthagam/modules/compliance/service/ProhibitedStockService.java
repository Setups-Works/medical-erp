package com.setupsworks.marunthagam.modules.compliance.service;

import java.util.Collection;
import java.util.List;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.compliance.repository.BannedDrugRepository;
import com.setupsworks.marunthagam.modules.inventory.api.ProhibitedStock;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** The banned and recalled list as billing, wholesale and purchase see it. Read only. */
@Service
class ProhibitedStockService implements ProhibitedStock {

    private final BannedDrugRepository drugs;

    ProhibitedStockService(BannedDrugRepository drugs) {
        this.drugs = drugs;
    }

    @Override
    @Transactional(readOnly = true)
    public List<Entry> active(UUID tenantId, Collection<UUID> itemIds) {
        return drugs.activeForItems(tenantId, itemIds).stream()
                .map(d -> new Entry(d.getItem().getId(), d.getItem().getName(), d.getBatchNo(),
                        d.getKind().name(), d.getReferenceNo())).toList();
    }
}
