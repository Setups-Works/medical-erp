package com.setupsworks.marunthagam.modules.party.service;

import java.util.Optional;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.party.api.CustomerCard;
import com.setupsworks.marunthagam.modules.party.repository.PartyMergeStore;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** {@link CustomerCard} over the party merge read query. No permission check: the caller's module does that. */
@Service
class CustomerCardService implements CustomerCard {

    private final PartyMergeStore parties;

    CustomerCardService(PartyMergeStore parties) {
        this.parties = parties;
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<Card> find(UUID tenantId, UUID customerId) {
        return parties.find(tenantId, customerId).filter(p -> "CUSTOMER".equals(p.type())).map(p -> {
            var into = parties.mergedInto(tenantId, customerId);
            return new Card(p.code(), p.name(), p.phone(), p.groupName(), p.creditDays(), p.creditLimit(), p.active(),
                    into.map(PartyMergeStore.MergedInto::id).orElse(null),
                    into.map(PartyMergeStore.MergedInto::name).orElse(null));
        });
    }
}
