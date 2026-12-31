package com.setupsworks.marunthagam.modules.party.service;

import java.util.Optional;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.party.api.CustomerTerms;
import com.setupsworks.marunthagam.modules.party.domain.Party;
import com.setupsworks.marunthagam.modules.party.repository.CreditStore;
import com.setupsworks.marunthagam.modules.party.repository.CustomerQueries;
import com.setupsworks.marunthagam.modules.party.repository.PartyMergeStore;
import com.setupsworks.marunthagam.modules.party.repository.PartyRepository;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** {@link CustomerTerms} (credit days are the effective ones: own, else the group's) over the customer read query, the opening-balance columns and the merge link. No permission check. */
@Service
class CustomerTermsService implements CustomerTerms {

    private final CustomerQueries customers;
    private final PartyRepository parties;
    private final PartyMergeStore merges;
    private final CreditStore credit;

    CustomerTermsService(CustomerQueries customers, PartyRepository parties, PartyMergeStore merges, CreditStore credit) {
        this.customers = customers;
        this.parties = parties;
        this.merges = merges;
        this.credit = credit;
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<Terms> find(UUID tenantId, UUID customerId) {
        return customers.findById(tenantId, customerId).map(d -> {
            var party = parties.findByTenantIdAndId(tenantId, customerId);
            var into = merges.mergedInto(tenantId, customerId);
            // PTY-12: the customer's own credit days, else their group's.
            Integer days = credit.customer(tenantId, customerId).map(c -> c.effective().days())
                    .orElse(d.row().creditDays());
            return new Terms(d.row().name(), d.row().gstin(), d.row().type(),
                    party.map(Party::getOpeningBalance).orElse(null),
                    party.map(Party::getOpeningSide).orElse(null),
                    into.map(PartyMergeStore.MergedInto::id).orElse(null),
                    into.map(PartyMergeStore.MergedInto::name).orElse(null), days);
        });
    }
}
