package com.setupsworks.marunthagam.modules.party.service;

import com.setupsworks.marunthagam.modules.party.domain.Party;
import com.setupsworks.marunthagam.modules.party.dto.response.PartyProfileResponse;
import com.setupsworks.marunthagam.modules.party.mapper.PartyProfileMapper;
import com.setupsworks.marunthagam.modules.party.repository.ContactPersonRepository;
import com.setupsworks.marunthagam.modules.party.repository.PartyAddressRepository;
import com.setupsworks.marunthagam.modules.party.repository.PartyLicenceRepository;

import org.springframework.stereotype.Component;

/** Reads the contacts, addresses and licences that Supplier details and Customer details both show. */
@Component
class PartyProfile {

    private final ContactPersonRepository contacts;
    private final PartyAddressRepository addresses;
    private final PartyLicenceRepository licences;
    private final PartyProfileMapper mapper;

    PartyProfile(ContactPersonRepository contacts, PartyAddressRepository addresses, PartyLicenceRepository licences,
            PartyProfileMapper mapper) {
        this.contacts = contacts;
        this.addresses = addresses;
        this.licences = licences;
        this.mapper = mapper;
    }

    PartyProfileResponse of(Party party) {
        return mapper.toResponse(party, contacts.findOfParty(party.getTenantId(), party.getId()),
                addresses.findOfParty(party.getTenantId(), party.getId()),
                licences.findOfParty(party.getTenantId(), party.getId()));
    }
}
