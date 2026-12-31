package com.setupsworks.marunthagam.modules.party.service;

import java.util.Optional;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.party.api.CustomerTerms;
import com.setupsworks.marunthagam.modules.party.domain.Party;
import com.setupsworks.marunthagam.modules.party.repository.PartyRepository;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** {@link CustomerTerms}: the credit days are the effective ones, own or else the group's (PTY-12). No permission check. */
@Service
class CustomerTermsService implements CustomerTerms {

    private final PartyRepository parties;

    CustomerTermsService(PartyRepository parties) {
        this.parties = parties;
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<Terms> find(UUID tenantId, UUID customerId) {
        return parties.findCustomer(tenantId, customerId).map(p -> {
            Party into = p.isMerged() ? parties.findByTenantIdAndId(tenantId, p.getMergedIntoId()).orElse(null) : null;
            return new Terms(p.getName(), p.getGstin(), p.getType().name(), p.getOpeningBalance(), p.getOpeningSide(),
                    into == null ? null : into.getId(), into == null ? null : into.getName(),
                    p.effectiveCredit().days());
        });
    }
}
