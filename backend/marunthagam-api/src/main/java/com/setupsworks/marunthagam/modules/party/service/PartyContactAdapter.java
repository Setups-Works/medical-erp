package com.setupsworks.marunthagam.modules.party.service;

import java.util.Optional;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.party.api.PartyContact;
import com.setupsworks.marunthagam.modules.party.repository.PartyReminderStore;

import org.springframework.stereotype.Service;

/** {@link PartyContact} over the reminder store, which already reads a party's phone, primary email and WhatsApp opt-in. */
@Service
class PartyContactAdapter implements PartyContact {

    private final PartyReminderStore store;

    PartyContactAdapter(PartyReminderStore store) {
        this.store = store;
    }

    @Override
    public Optional<Contact> find(UUID tenantId, UUID partyId) {
        return store.party(tenantId, partyId).map(p -> new Contact(p.type(), p.name(), p.phone(), p.email(),
                store.find(tenantId, partyId).map(r -> r.whatsappOptIn()).orElse(false), p.merged()));
    }
}
