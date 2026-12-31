package com.setupsworks.marunthagam.modules.fieldsales.service;

import java.util.List;
import java.util.UUID;

import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

import com.setupsworks.marunthagam.modules.fieldsales.repository.FieldVisitStore;
import com.setupsworks.marunthagam.modules.party.api.PartiesMerged;
import com.setupsworks.marunthagam.modules.party.api.PartyLinkCounter;

/** Visits follow a customer that is merged into another. */
@Component
class FieldPartyEvents implements PartyLinkCounter {

    private final FieldVisitStore store;

    FieldPartyEvents(FieldVisitStore store) {
        this.store = store;
    }

    @EventListener
    void on(PartiesMerged e) {
        e.moved("field_visit", "Salesman visits", store.repointCustomer(e.tenantId(), e.keepId(), e.mergedId()));
    }

    @Override
    public List<Link> count(UUID tenantId, UUID partyId) {
        return List.of(new Link("field_visit", "Salesman visits", store.countCustomer(tenantId, partyId), true));
    }
}
