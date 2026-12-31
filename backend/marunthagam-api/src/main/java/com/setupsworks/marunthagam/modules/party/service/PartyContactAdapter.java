package com.setupsworks.marunthagam.modules.party.service;

import java.util.Optional;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.party.api.PartyContact;
import com.setupsworks.marunthagam.modules.party.domain.ContactPerson;
import com.setupsworks.marunthagam.modules.party.domain.PaymentReminderRule;
import com.setupsworks.marunthagam.modules.party.repository.ContactPersonRepository;
import com.setupsworks.marunthagam.modules.party.repository.PartyRepository;
import com.setupsworks.marunthagam.modules.party.repository.PaymentReminderRuleRepository;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** {@link PartyContact}: the party's phone, its primary contact's email and the WhatsApp consent. No permission check. */
@Service
class PartyContactAdapter implements PartyContact {

    private final PartyRepository parties;
    private final ContactPersonRepository contacts;
    private final PaymentReminderRuleRepository rules;

    PartyContactAdapter(PartyRepository parties, ContactPersonRepository contacts, PaymentReminderRuleRepository rules) {
        this.parties = parties;
        this.contacts = contacts;
        this.rules = rules;
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<Contact> find(UUID tenantId, UUID partyId) {
        return parties.findByTenantIdAndId(tenantId, partyId).map(p -> new Contact(p.getType().name(), p.getName(),
                p.getPhone(), contacts.findPrimary(tenantId, partyId).map(ContactPerson::getEmail).orElse(null),
                rules.findByTenantIdAndPartyId(tenantId, partyId).map(PaymentReminderRule::isWhatsappOptIn)
                        .orElse(false), p.isMerged()));
    }
}
