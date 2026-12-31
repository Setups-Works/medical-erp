package com.setupsworks.marunthagam.modules.pricing.service;

import java.util.List;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.catalog.api.ItemsMerged;
import com.setupsworks.marunthagam.modules.party.api.PartiesMerged;
import com.setupsworks.marunthagam.modules.party.api.PartyLinkCounter;
import com.setupsworks.marunthagam.modules.pricing.repository.OfferUseRepository;
import com.setupsworks.marunthagam.modules.pricing.repository.SavedOfferTargetRepository;

import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

/** Medicine and customer merges (CAT-11, PTY-31): offers and their uses follow the one that stays, in the merge's own transaction. */
@Component
class OfferMergeListener implements PartyLinkCounter {

    private final SavedOfferTargetRepository targets;
    private final OfferUseRepository uses;

    OfferMergeListener(SavedOfferTargetRepository targets, OfferUseRepository uses) {
        this.targets = targets;
        this.uses = uses;
    }

    @EventListener
    void on(ItemsMerged e) {
        targets.dropDoubled(e.tenantId(), e.keepId(), e.mergedId());
        targets.moveToSurvivor(e.tenantId(), e.keepId(), e.mergedId());
    }

    @EventListener
    void on(PartiesMerged e) {
        if (!"SUPPLIER".equals(e.kind())) {
            e.moved("offer_use", "Offers used", uses.moveToSurvivor(e.tenantId(), e.keepId(), e.mergedId()));
        }
    }

    @Override
    public List<Link> count(UUID tenantId, UUID partyId) {
        return List.of(new Link("offer_use", "Offers used", uses.countByTenantIdAndPartyId(tenantId, partyId), true));
    }
}
