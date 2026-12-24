package com.setupsworks.marunthagam.modules.catalog.service;

import java.util.List;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.catalog.repository.CatalogPartyLinkStore;
import com.setupsworks.marunthagam.modules.party.api.PartiesMerged;
import com.setupsworks.marunthagam.modules.party.api.PartyLinkCounter;

import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

/** Party merge (PTY-31): a merged-away supplier's place in the medicines' preferred-supplier lists goes to the survivor. */
@Component
class CatalogPartyMergeListener implements PartyLinkCounter {

    private final CatalogPartyLinkStore store;

    CatalogPartyMergeListener(CatalogPartyLinkStore store) {
        this.store = store;
    }

    @EventListener
    void on(PartiesMerged e) {
        if ("SUPPLIER".equals(e.kind())) {
            e.moved("item_preferred_supplier", "Preferred supplier entries",
                    store.repointPreferred(e.tenantId(), e.keepId(), e.mergedId()));
        }
    }

    @Override
    public List<Link> count(UUID tenantId, UUID partyId) {
        return List.of(new Link("item_preferred_supplier", "Preferred supplier entries",
                store.countPreferred(tenantId, partyId), true));
    }
}
