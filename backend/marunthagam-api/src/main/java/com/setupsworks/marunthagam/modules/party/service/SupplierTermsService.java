package com.setupsworks.marunthagam.modules.party.service;

import java.util.Optional;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.party.api.SupplierTerms;
import com.setupsworks.marunthagam.modules.party.repository.PartyGroupStore;
import com.setupsworks.marunthagam.modules.party.repository.SupplierQueries;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** {@link SupplierTerms} over the supplier read query and the opening-balance columns. No permission check. */
@Service
class SupplierTermsService implements SupplierTerms {

    private final SupplierQueries suppliers;
    private final PartyGroupStore terms;

    SupplierTermsService(SupplierQueries suppliers, PartyGroupStore terms) {
        this.suppliers = suppliers;
        this.terms = terms;
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<Terms> find(UUID tenantId, UUID supplierId) {
        return suppliers.findById(tenantId, supplierId).flatMap(d -> terms.terms(tenantId, supplierId)
                .map(t -> new Terms(d.row().creditDays(), t.openingBalance(), t.openingSide())));
    }
}
