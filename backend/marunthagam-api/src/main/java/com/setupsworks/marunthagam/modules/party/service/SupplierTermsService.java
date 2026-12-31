package com.setupsworks.marunthagam.modules.party.service;

import java.util.Optional;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.party.api.SupplierTerms;
import com.setupsworks.marunthagam.modules.party.repository.PartyRepository;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** {@link SupplierTerms}. No permission check: the caller's module does that. */
@Service
class SupplierTermsService implements SupplierTerms {

    private final PartyRepository parties;

    SupplierTermsService(PartyRepository parties) {
        this.parties = parties;
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<Terms> find(UUID tenantId, UUID supplierId) {
        return parties.findSupplier(tenantId, supplierId)
                .map(p -> new Terms(p.getCreditDays(), p.getOpeningBalance(), p.getOpeningSide()));
    }
}
