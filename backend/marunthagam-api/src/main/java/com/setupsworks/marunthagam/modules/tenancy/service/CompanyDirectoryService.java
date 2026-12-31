package com.setupsworks.marunthagam.modules.tenancy.service;

import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

import com.setupsworks.marunthagam.modules.tenancy.api.CompanyDirectory;
import com.setupsworks.marunthagam.modules.tenancy.api.LookupLists;
import com.setupsworks.marunthagam.modules.tenancy.api.TenantFacade;
import com.setupsworks.marunthagam.modules.tenancy.domain.Company;
import com.setupsworks.marunthagam.modules.tenancy.repository.CompanyRepository;
import com.setupsworks.marunthagam.security.TenantContext;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Reads the current tenant's companies for other modules. No permission check here: the calling page owns that. */
@Service
class CompanyDirectoryService implements CompanyDirectory {

    private static final String REGISTRATION_TYPE_LIST = "registration_type";

    private final CompanyRepository companies;
    private final LookupLists lookups;
    private final TenantFacade tenants;

    CompanyDirectoryService(CompanyRepository companies, LookupLists lookups, TenantFacade tenants) {
        this.companies = companies;
        this.lookups = lookups;
        this.tenants = tenants;
    }

    @Override
    @Transactional(readOnly = true)
    public List<CompanyRegistration> registrations() {
        Map<String, String> typeLabels = lookups.options(REGISTRATION_TYPE_LIST).stream()
                .collect(Collectors.toMap(LookupLists.LookupItem::code, LookupLists.LookupItem::label));
        return companies.findByTenantIdOrderByPrimaryDescCreatedAtAscIdAsc(TenantContext.requireTenantId()).stream()
                .map(c -> view(c, typeLabels)).toList();
    }

    private CompanyRegistration view(Company c, Map<String, String> typeLabels) {
        Company.Details d = c.details();
        return new CompanyRegistration(c.getId(), d.legalName(), d.tradeName(), d.gstin() == null ? null : d.gstin().trim(),
                d.registrationType(), typeLabels.getOrDefault(d.registrationType(), d.registrationType()),
                d.stateCode(), tenants.stateName(d.stateCode()).orElse(d.stateCode()), d.pan() == null ? null : d.pan().trim(),
                c.isPrimary());
    }
}
