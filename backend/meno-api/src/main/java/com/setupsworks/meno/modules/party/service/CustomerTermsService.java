package com.setupsworks.meno.modules.party.service;

import java.util.Optional;
import java.util.UUID;

import com.setupsworks.meno.modules.party.api.CustomerTerms;
import com.setupsworks.meno.modules.party.repository.CustomerQueries;
import com.setupsworks.meno.modules.party.repository.PartyGroupStore;
import com.setupsworks.meno.modules.party.repository.PartyMergeStore;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** {@link CustomerTerms} over the customer read query, the opening-balance columns and the merge link. No permission check. */
@Service
class CustomerTermsService implements CustomerTerms {

    private final CustomerQueries customers;
    private final PartyGroupStore terms;
    private final PartyMergeStore merges;

    CustomerTermsService(CustomerQueries customers, PartyGroupStore terms, PartyMergeStore merges) {
        this.customers = customers;
        this.terms = terms;
        this.merges = merges;
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<Terms> find(UUID tenantId, UUID customerId) {
        return customers.findById(tenantId, customerId).map(d -> {
            var t = terms.terms(tenantId, customerId);
            var into = merges.mergedInto(tenantId, customerId);
            return new Terms(d.row().name(), d.row().gstin(), d.row().type(),
                    t.map(PartyGroupStore.Terms::openingBalance).orElse(null),
                    t.map(PartyGroupStore.Terms::openingSide).orElse(null),
                    into.map(PartyMergeStore.MergedInto::id).orElse(null),
                    into.map(PartyMergeStore.MergedInto::name).orElse(null), d.row().creditDays());
        });
    }
}
