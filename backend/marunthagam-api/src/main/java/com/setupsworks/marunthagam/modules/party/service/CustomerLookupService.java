package com.setupsworks.marunthagam.modules.party.service;

import java.util.Optional;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.party.api.CustomerLookup;
import com.setupsworks.marunthagam.modules.party.repository.CustomerQueries;
import com.setupsworks.marunthagam.modules.party.repository.PartyMergeStore;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** {@link CustomerLookup} over the customer read queries. No permission check: the caller's module does that. */
@Service
class CustomerLookupService implements CustomerLookup {

    private final CustomerQueries queries;
    private final PartyMergeStore merges;

    CustomerLookupService(CustomerQueries queries, PartyMergeStore merges) {
        this.queries = queries;
        this.merges = merges;
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<CustomerRef> find(UUID tenantId, UUID id) {
        return queries.findById(tenantId, id).map(d -> new CustomerRef(d.row().id(), d.row().name(), d.row().active(),
                merges.mergedInto(tenantId, id).isPresent()));
    }

    @Override
    @Transactional(readOnly = true)
    public boolean isRetail(UUID tenantId, UUID id) {
        return queries.findById(tenantId, id).map(d -> "CUSTOMER".equals(d.row().type())).orElse(false);
    }

    /** The first two digits of a GSTIN are its state; without one, the state on the customer's own record. */
    @Override
    @Transactional(readOnly = true)
    public Optional<TaxPlace> taxPlace(UUID tenantId, UUID id) {
        return queries.findById(tenantId, id).map(d -> {
            String gstin = d.row().gstin();
            return new TaxPlace(gstin, gstin != null && gstin.length() > 2 ? gstin.substring(0, 2) : d.row().stateCode());
        });
    }
}
