package com.setupsworks.marunthagam.modules.party.service;

import java.util.List;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.party.api.PartyGstinFacts;
import com.setupsworks.marunthagam.modules.party.repository.PartyGstinQueries;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** {@link PartyGstinFacts} over {@link PartyGstinQueries}. No permission check: the caller's module does that. */
@Service
class PartyGstinFactsService implements PartyGstinFacts {

    private final PartyGstinQueries queries;

    PartyGstinFactsService(PartyGstinQueries queries) {
        this.queries = queries;
    }

    @Override
    @Transactional(readOnly = true)
    public List<PartyGstin> withGstin(UUID tenantId, int limit) {
        return queries.withGstin(tenantId, limit);
    }
}
