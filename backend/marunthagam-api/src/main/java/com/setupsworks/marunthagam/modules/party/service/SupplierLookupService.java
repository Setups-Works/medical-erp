package com.setupsworks.marunthagam.modules.party.service;

import java.util.Optional;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.party.api.SupplierLookup;
import com.setupsworks.marunthagam.modules.party.repository.PartyRepository;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** {@link SupplierLookup}. No permission check: the caller's module does that. */
@Service
class SupplierLookupService implements SupplierLookup {

    private final PartyRepository parties;

    SupplierLookupService(PartyRepository parties) {
        this.parties = parties;
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<SupplierRef> find(UUID tenantId, UUID id) {
        return parties.findSupplier(tenantId, id).map(p -> new SupplierRef(p.getId(), p.getCode(), p.getName(),
                p.getGstin(), p.isActive(), p.isMerged()));
    }
}
