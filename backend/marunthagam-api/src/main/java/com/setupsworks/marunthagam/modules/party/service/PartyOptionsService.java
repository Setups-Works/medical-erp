package com.setupsworks.marunthagam.modules.party.service;

import com.setupsworks.marunthagam.modules.party.dto.response.PartyOptionsResponse;
import com.setupsworks.marunthagam.modules.party.dto.response.PartyOptionsResponse.StateOption;
import com.setupsworks.marunthagam.modules.party.mapper.PartyOptionsMapper;
import com.setupsworks.marunthagam.modules.party.repository.RegistrationTypeRepository;
import com.setupsworks.marunthagam.modules.tenancy.api.LookupLists;
import com.setupsworks.marunthagam.modules.tenancy.api.TenantFacade;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * The option lists the Add supplier / Add customer forms are built from (rule 13: no list is written in the page). The
 * public registration form (PTY-33) shows them too; they hold no tenant data.
 */
@Service
public class PartyOptionsService {

    private final LookupLists lookups;
    private final RegistrationTypeRepository registrationTypes;
    private final PartyOptionsMapper mapper;
    private final TenantFacade tenants;

    PartyOptionsService(LookupLists lookups, RegistrationTypeRepository registrationTypes, PartyOptionsMapper mapper,
            TenantFacade tenants) {
        this.lookups = lookups;
        this.registrationTypes = registrationTypes;
        this.mapper = mapper;
        this.tenants = tenants;
    }

    @Transactional(readOnly = true)
    public PartyOptionsResponse options() {
        return new PartyOptionsResponse(lookups.options("vendor_type"),
                lookups.options("customer_type").stream().filter(o -> !PartyAddService.DOCTOR_KIND.equals(o.code()))
                        .toList(),
                registrationTypes.findByActiveTrueOrderBySortOrder().stream().map(mapper::toOption).toList(),
                lookups.options("rate_tax_mode"), lookups.options("party_contact_type"),
                lookups.options("party_address_type"), lookups.options("party_licence_kind"),
                lookups.options("drug_licence_form"),
                tenants.activeStates().stream().map(s -> new StateOption(s.code(), s.name())).toList());
    }
}
