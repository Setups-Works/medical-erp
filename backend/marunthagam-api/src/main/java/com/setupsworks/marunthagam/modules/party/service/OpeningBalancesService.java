package com.setupsworks.marunthagam.modules.party.service;

import java.util.UUID;

import com.setupsworks.marunthagam.modules.party.api.OpeningBalances;
import com.setupsworks.marunthagam.modules.party.repository.PartyGroupStore;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** {@link OpeningBalances} over {@code party}. */
@Service
class OpeningBalancesService implements OpeningBalances {

    private final PartyGroupStore store;

    OpeningBalancesService(PartyGroupStore store) {
        this.store = store;
    }

    @Override
    @Transactional(readOnly = true)
    public OpeningTotals openingTotals(UUID tenantId) {
        return store.openingTotals(tenantId);
    }
}
