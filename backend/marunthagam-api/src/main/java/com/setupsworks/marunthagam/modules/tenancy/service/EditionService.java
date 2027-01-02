package com.setupsworks.marunthagam.modules.tenancy.service;

import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

import com.setupsworks.marunthagam.modules.tenancy.api.LookupLists;
import com.setupsworks.marunthagam.modules.tenancy.api.LookupLists.LookupItem;
import com.setupsworks.marunthagam.modules.tenancy.api.TenantEdition;
import com.setupsworks.marunthagam.modules.tenancy.domain.Company;
import com.setupsworks.marunthagam.modules.tenancy.domain.Licence;
import com.setupsworks.marunthagam.modules.tenancy.domain.Tenant;
import com.setupsworks.marunthagam.modules.tenancy.repository.BusinessTypeLicenceRepository;
import com.setupsworks.marunthagam.modules.tenancy.repository.CompanyRepository;
import com.setupsworks.marunthagam.modules.tenancy.repository.TenantRepository;
import com.setupsworks.marunthagam.security.TenantContext;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** The business's edition (PLT-02): read from its firms, and first set from the business type chosen in set-up. */
@Service
public class EditionService implements TenantEdition {

    static final String BOTH = "BOTH";
    private static final String RETAIL = "RETAIL";
    static final String WHOLESALE = "WHOLESALE";

    /** {@code businessName}: the name given at sign-up, for the phone app's More screen. */
    public record MyEdition(String code, String label, String businessName) {
    }

    private final CompanyRepository companies;
    private final TenantRepository tenants;
    private final BusinessTypeLicenceRepository businessTypeLicences;
    private final LookupLists lookups;

    EditionService(CompanyRepository companies, TenantRepository tenants,
            BusinessTypeLicenceRepository businessTypeLicences, LookupLists lookups) {
        this.companies = companies;
        this.tenants = tenants;
        this.businessTypeLicences = businessTypeLicences;
        this.lookups = lookups;
    }

    /** For every signed-in person: the menus and the top bar need it, whatever they may do. */
    @Transactional(readOnly = true)
    public MyEdition mine() {
        String code = code();
        return new MyEdition(code, lookups.options(FirmService.EDITION_LIST).stream()
                .filter(o -> o.code().equals(code)).map(LookupItem::label).findFirst().orElse(code),
                tenants.findById(TenantContext.requireTenantId()).map(Tenant::getName).orElse(null));
    }

    @Override
    @Transactional(readOnly = true)
    public String code() {
        UUID tenantId = TenantContext.requireTenantId();
        Set<String> editions = companies.findByTenantIdOrderByPrimaryDescCreatedAtAscIdAsc(tenantId).stream()
                .filter(Company::isActive).map(Company::getEdition).collect(Collectors.toSet());
        if (editions.isEmpty()) {
            return forBusinessType(tenants.findById(tenantId).map(Tenant::getBusinessType).orElse(null));
        }
        return editions.size() == 1 ? editions.iterator().next() : BOTH;
    }

    /** The drug licences a business type needs say what it sells as: retail only, wholesale only, or both. */
    String forBusinessType(String businessType) {
        if (businessType == null) {
            return BOTH;
        }
        Set<String> kinds = businessTypeLicences.findByBusinessType(businessType).stream()
                .map(l -> l.getLicenceKind()).collect(Collectors.toSet());
        boolean retail = kinds.contains(Licence.Kind.DRUG_RETAIL.name());
        boolean wholesale = kinds.contains(Licence.Kind.DRUG_WHOLESALE.name());
        return retail == wholesale ? BOTH : retail ? RETAIL : WHOLESALE;
    }
}
