package com.setupsworks.marunthagam.modules.party.service;

import java.util.Optional;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.party.api.CustomerCard;
import com.setupsworks.marunthagam.modules.party.domain.Party;
import com.setupsworks.marunthagam.modules.party.domain.PartyType;
import com.setupsworks.marunthagam.modules.party.repository.PartyRepository;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** {@link CustomerCard}: retail customers only. No permission check: the caller's module does that. */
@Service
class CustomerCardService implements CustomerCard {

    private final PartyRepository parties;

    CustomerCardService(PartyRepository parties) {
        this.parties = parties;
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<Card> find(UUID tenantId, UUID customerId) {
        return parties.findByTenantIdAndId(tenantId, customerId).filter(p -> p.getType() == PartyType.CUSTOMER).map(p -> {
            Party into = p.isMerged() ? parties.findByTenantIdAndId(tenantId, p.getMergedIntoId()).orElse(null) : null;
            return new Card(p.getCode(), p.getName(), p.getPhone(), p.getGroup() == null ? null : p.getGroup().getName(),
                    p.getCreditDays(), p.getCreditLimit(), p.isActive(), into == null ? null : into.getId(),
                    into == null ? null : into.getName());
        });
    }
}
