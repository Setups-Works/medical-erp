package com.setupsworks.marunthagam.modules.party.service;

import java.util.List;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.party.api.PartyLinkCounter;
import com.setupsworks.marunthagam.modules.party.repository.PartyMergeStore;

import org.springframework.stereotype.Component;

/**
 * What the party module itself holds for a party, for the Party merge preview. Licences move to the survivor (a
 * licence the survivor already holds stays); contacts and addresses stay on the merged party because a party has
 * exactly one primary contact and one billing address.
 */
@Component
class PartyOwnLinks implements PartyLinkCounter {

    private final PartyMergeStore store;

    PartyOwnLinks(PartyMergeStore store) {
        this.store = store;
    }

    @Override
    public List<Link> count(UUID tenantId, UUID partyId) {
        return List.of(new Link("party_licence", "Licences", store.countLicences(tenantId, partyId), true),
                new Link("party_contact", "Contacts (stay on the merged record)", store.countContacts(tenantId, partyId), false),
                new Link("party_address", "Addresses (stay on the merged record)", store.countAddresses(tenantId, partyId), false));
    }
}
