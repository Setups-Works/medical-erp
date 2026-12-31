package com.setupsworks.marunthagam.modules.party.service;

import java.util.List;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.party.api.PartyLinkCounter;
import com.setupsworks.marunthagam.modules.party.repository.ContactPersonRepository;
import com.setupsworks.marunthagam.modules.party.repository.PartyAddressRepository;
import com.setupsworks.marunthagam.modules.party.repository.PartyLicenceRepository;

import org.springframework.stereotype.Component;

/**
 * What the party module itself holds for a party, for the Party merge preview. Licences move to the survivor (a
 * licence the survivor already holds stays); contacts and addresses stay on the merged party because a party has
 * exactly one primary contact and one billing address.
 */
@Component
class PartyOwnLinks implements PartyLinkCounter {

    private final PartyLicenceRepository licences;
    private final ContactPersonRepository contacts;
    private final PartyAddressRepository addresses;

    PartyOwnLinks(PartyLicenceRepository licences, ContactPersonRepository contacts, PartyAddressRepository addresses) {
        this.licences = licences;
        this.contacts = contacts;
        this.addresses = addresses;
    }

    @Override
    public List<Link> count(UUID tenantId, UUID partyId) {
        return List.of(new Link("party_licence", "Licences", licences.countOfParty(tenantId, partyId), true),
                new Link("party_contact", "Contacts (stay on the merged record)",
                        contacts.countByTenantIdAndPartyId(tenantId, partyId), false),
                new Link("party_address", "Addresses (stay on the merged record)",
                        addresses.countByTenantIdAndPartyId(tenantId, partyId), false));
    }
}
