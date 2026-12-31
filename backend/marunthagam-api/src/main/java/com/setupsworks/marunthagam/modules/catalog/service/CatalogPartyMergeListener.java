package com.setupsworks.marunthagam.modules.catalog.service;

import java.util.List;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.catalog.repository.PreferredSupplierRepository;
import com.setupsworks.marunthagam.modules.party.api.PartiesMerged;
import com.setupsworks.marunthagam.modules.party.api.PartyLinkCounter;

import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

/** Party merge (PTY-31): a merged-away supplier's place in the medicines' preferred-supplier lists goes to the survivor. */
@Component
class CatalogPartyMergeListener implements PartyLinkCounter {

    private final PreferredSupplierRepository suppliers;

    CatalogPartyMergeListener(PreferredSupplierRepository suppliers) {
        this.suppliers = suppliers;
    }

    @EventListener
    void on(PartiesMerged e) {
        if ("SUPPLIER".equals(e.kind())) {
            e.moved("item_preferred_supplier", "Preferred supplier entries",
                    suppliers.repoint(e.tenantId(), e.keepId(), e.mergedId()));
        }
    }

    @Override
    public List<Link> count(UUID tenantId, UUID partyId) {
        return List.of(new Link("item_preferred_supplier", "Preferred supplier entries",
                suppliers.countByTenantIdAndSupplierId(tenantId, partyId), true));
    }
}
