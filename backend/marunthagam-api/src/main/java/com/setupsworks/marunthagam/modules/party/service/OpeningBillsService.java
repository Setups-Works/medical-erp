package com.setupsworks.marunthagam.modules.party.service;

import java.util.List;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.party.api.OpeningBills;
import com.setupsworks.marunthagam.modules.party.repository.OpeningBillStore;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** {@link OpeningBills} over {@code party_opening_bill}. No permission check. */
@Service
class OpeningBillsService implements OpeningBills {

    private final OpeningBillStore store;

    OpeningBillsService(OpeningBillStore store) {
        this.store = store;
    }

    @Override
    @Transactional(readOnly = true)
    public List<Bill> list(UUID tenantId, UUID partyId) {
        return store.list(tenantId, partyId);
    }
}
