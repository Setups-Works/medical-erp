package com.setupsworks.marunthagam.modules.party.service;

import java.util.Optional;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.party.api.CustomerLookup;
import com.setupsworks.marunthagam.modules.party.domain.PartyType;
import com.setupsworks.marunthagam.modules.party.repository.PartyRepository;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** {@link CustomerLookup}. No permission check: the caller's module does that. */
@Service
@Transactional(readOnly = true)
class CustomerLookupService implements CustomerLookup {

    private final PartyRepository parties;

    CustomerLookupService(PartyRepository parties) {
        this.parties = parties;
    }

    @Override
    public Optional<CustomerRef> find(UUID tenantId, UUID id) {
        return parties.findCustomer(tenantId, id)
                .map(p -> new CustomerRef(p.getId(), p.getName(), p.isActive(), p.isMerged()));
    }

    @Override
    public boolean isRetail(UUID tenantId, UUID id) {
        return parties.findCustomer(tenantId, id).map(p -> p.getType() == PartyType.CUSTOMER).orElse(false);
    }

    /** The first two digits of a GSTIN are its state; without one, the state on the customer's own record. */
    @Override
    public Optional<TaxPlace> taxPlace(UUID tenantId, UUID id) {
        return parties.findCustomer(tenantId, id).map(p -> {
            String gstin = p.getGstin();
            return new TaxPlace(gstin, gstin != null && gstin.length() > 2 ? gstin.substring(0, 2) : p.getStateCode());
        });
    }
}
