package com.setupsworks.marunthagam.modules.sales.service;

import com.setupsworks.marunthagam.modules.catalog.api.ItemsMerged;
import com.setupsworks.marunthagam.modules.sales.repository.SalesTargetStore;

import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

/** Medicine merge (CAT-11): sales targets of the duplicate move to the medicine that stays, in the merge's own transaction. */
@Component
class SalesTargetMergeListener {

    private final SalesTargetStore store;

    SalesTargetMergeListener(SalesTargetStore store) {
        this.store = store;
    }

    @EventListener
    void on(ItemsMerged e) {
        store.repointItem(e.tenantId(), e.keepId(), e.mergedId());
    }
}
