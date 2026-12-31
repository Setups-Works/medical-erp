package com.setupsworks.marunthagam.modules.sales.service;

import com.setupsworks.marunthagam.modules.catalog.api.ItemsMerged;
import com.setupsworks.marunthagam.modules.sales.repository.SalesTargetRepository;

import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

/** Medicine merge (CAT-11): sales targets of the duplicate move to the medicine that stays, in the merge's own transaction. */
@Component
class SalesTargetMergeListener {

    private final SalesTargetRepository targets;

    SalesTargetMergeListener(SalesTargetRepository targets) {
        this.targets = targets;
    }

    @EventListener
    void on(ItemsMerged e) {
        targets.repointItem(e.tenantId(), e.keepId(), e.mergedId());
    }
}
