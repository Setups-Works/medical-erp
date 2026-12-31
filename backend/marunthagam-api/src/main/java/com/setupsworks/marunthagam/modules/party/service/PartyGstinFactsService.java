package com.setupsworks.marunthagam.modules.party.service;

import java.util.List;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.party.api.PartyGstinFacts;
import com.setupsworks.marunthagam.modules.party.domain.PartyType;
import com.setupsworks.marunthagam.modules.party.repository.PartyRepository;

import org.springframework.data.domain.Limit;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** {@link PartyGstinFacts}. No permission check: the caller's module does that. */
@Service
class PartyGstinFactsService implements PartyGstinFacts {

    private final PartyRepository parties;

    PartyGstinFactsService(PartyRepository parties) {
        this.parties = parties;
    }

    @Override
    @Transactional(readOnly = true)
    public List<PartyGstin> withGstin(UUID tenantId, int limit) {
        return parties.findWithGstin(tenantId, PartyType.DOCTOR, Limit.of(limit)).stream().map(p -> new PartyGstin(
                p.getId(), p.getType().name(), p.getCode(), p.getName(), p.getGstin(), p.getStateCode())).toList();
    }
}
