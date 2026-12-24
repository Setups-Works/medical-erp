package com.setupsworks.marunthagam.modules.party.service;

import java.util.Optional;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.party.api.SupplierLookup;
import com.setupsworks.marunthagam.modules.party.repository.PartyMergeStore;
import com.setupsworks.marunthagam.modules.party.repository.SupplierQueries;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** {@link SupplierLookup} over the supplier read queries. No permission check: the caller's module does that. */
@Service
class SupplierLookupService implements SupplierLookup {

    private final SupplierQueries queries;
    private final PartyMergeStore merges;

    SupplierLookupService(SupplierQueries queries, PartyMergeStore merges) {
        this.queries = queries;
        this.merges = merges;
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<SupplierRef> find(UUID tenantId, UUID id) {
        return queries.findById(tenantId, id).map(d -> new SupplierRef(d.row().id(), d.row().code(), d.row().name(),
                d.row().gstin(), d.row().active(), merges.mergedInto(tenantId, id).isPresent()));
    }
}
