package com.setupsworks.marunthagam.modules.party.service;

import java.util.Optional;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.party.api.SupplierTerms;
import com.setupsworks.marunthagam.modules.party.repository.PartyRepository;
import com.setupsworks.marunthagam.modules.party.repository.SupplierQueries;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** {@link SupplierTerms} over the supplier read query and the opening-balance columns. No permission check. */
@Service
class SupplierTermsService implements SupplierTerms {

    private final SupplierQueries suppliers;
    private final PartyRepository parties;

    SupplierTermsService(SupplierQueries suppliers, PartyRepository parties) {
        this.suppliers = suppliers;
        this.parties = parties;
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<Terms> find(UUID tenantId, UUID supplierId) {
        return suppliers.findById(tenantId, supplierId).flatMap(d -> parties.findByTenantIdAndId(tenantId, supplierId)
                .map(p -> new Terms(d.row().creditDays(), p.getOpeningBalance(), p.getOpeningSide())));
    }
}
