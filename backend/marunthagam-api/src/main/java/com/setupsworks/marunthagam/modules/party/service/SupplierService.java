package com.setupsworks.marunthagam.modules.party.service;

import java.util.Set;
import java.util.UUID;

import com.setupsworks.marunthagam.common.persistence.Paging;
import com.setupsworks.marunthagam.modules.party.domain.Party;
import com.setupsworks.marunthagam.modules.party.domain.PartyType;
import com.setupsworks.marunthagam.modules.party.dto.response.SupplierDetailResponse;
import com.setupsworks.marunthagam.modules.party.dto.response.SupplierPageResponse;
import com.setupsworks.marunthagam.modules.party.mapper.SupplierMapper;
import com.setupsworks.marunthagam.modules.party.repository.PartyRepository;
import com.setupsworks.marunthagam.modules.party.repository.PartySpecifications;
import com.setupsworks.marunthagam.modules.tenancy.api.TenantFacade;
import com.setupsworks.marunthagam.security.TenantContext;

import org.springframework.data.domain.Page;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** The supplier list and details (PTY-01). Customers and doctors never show. {@link PartyAddService} adds a supplier. */
@Service
public class SupplierService {

    private final PartyRepository parties;
    private final PartyProfile profile;
    private final SupplierMapper mapper;
    private final TenantFacade tenants;

    SupplierService(PartyRepository parties, PartyProfile profile, SupplierMapper mapper, TenantFacade tenants) {
        this.parties = parties;
        this.profile = profile;
        this.mapper = mapper;
        this.tenants = tenants;
    }

    @Transactional(readOnly = true)
    public SupplierPageResponse list(String q, Boolean active, int page, int size) {
        Page<Party> found = parties.findAll(PartySpecifications.matching(TenantContext.requireTenantId(),
                Set.of(PartyType.SUPPLIER), PartySearch.term(q), active), Paging.at(page, size));
        return new SupplierPageResponse(found.map(mapper::toSummary).getContent(), page, size,
                found.getTotalElements(), found.getTotalPages());
    }

    @Transactional(readOnly = true)
    public SupplierDetailResponse get(UUID id) {
        UUID tenantId = TenantContext.requireTenantId();
        Party party = parties.findSupplier(tenantId, id).orElseThrow(PartyErrors::supplierNotFound);
        String state = party.getStateCode() == null ? null : tenants.stateName(party.getStateCode()).orElse(null);
        Party replacement = party.isMerged()
                ? parties.findByTenantIdAndId(tenantId, party.getMergedIntoId()).orElse(null) : null;
        return mapper.toDetail(party, state, profile.of(party), replacement);
    }
}
