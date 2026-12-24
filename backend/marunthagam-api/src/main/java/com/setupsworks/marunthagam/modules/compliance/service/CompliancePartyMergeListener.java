package com.setupsworks.marunthagam.modules.compliance.service;

import java.util.List;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.compliance.repository.CustomerHealthStore;
import com.setupsworks.marunthagam.modules.party.api.PartyLinkCounter;

import org.springframework.stereotype.Component;

/**
 * Party merge (PTY-31): a customer's health notes are NOT moved. They are encrypted for that customer (the party id
 * is part of the key context) and are a person's own record, so they stay on the merged record, still readable
 * there under the same purpose-logged access. This only tells the merge preview they exist.
 */
@Component
class CompliancePartyMergeListener implements PartyLinkCounter {

    private final CustomerHealthStore store;

    CompliancePartyMergeListener(CustomerHealthStore store) {
        this.store = store;
    }

    @Override
    public List<Link> count(UUID tenantId, UUID partyId) {
        return List.of(new Link("customer_health", "Health notes (stay on the merged record)",
                store.countNotes(tenantId, partyId), false));
    }
}
