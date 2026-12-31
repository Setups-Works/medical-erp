package com.setupsworks.marunthagam.modules.tenancy.service;

import java.time.Clock;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.tenancy.api.FinancialYears;
import com.setupsworks.marunthagam.modules.tenancy.domain.Company;
import com.setupsworks.marunthagam.modules.tenancy.domain.FinancialYear;
import com.setupsworks.marunthagam.modules.tenancy.repository.CompanyRepository;
import com.setupsworks.marunthagam.modules.tenancy.repository.FinancialYearRepository;
import com.setupsworks.marunthagam.security.TenantContext;

import org.springframework.stereotype.Component;

@Component
class FinancialYearBook implements FinancialYears {

    private final FinancialYearRepository years;
    private final CompanyRepository companies;
    private final Clock clock;

    FinancialYearBook(FinancialYearRepository years, CompanyRepository companies, Clock clock) {
        this.years = years;
        this.companies = companies;
        this.clock = clock;
    }

    @Override
    public List<Year> years(UUID tenantId) {
        List<FinancialYear> all = years.findByTenantIdOrderByStartDateDesc(tenantId);
        return companies.findByTenantIdOrderByCreatedAtAscIdAsc(tenantId).stream().flatMap(c -> all.stream()
                .filter(y -> y.getCompanyId().equals(c.getId())).map(y -> year(y, c))).toList();
    }

    @Override
    public Optional<Year> year(UUID tenantId, UUID id) {
        return years.findByTenantIdAndId(tenantId, id).map(y -> year(tenantId, y));
    }

    @Override
    public Optional<Year> lock(UUID tenantId, UUID id) {
        return years.findForUpdate(tenantId, id).map(y -> year(tenantId, y));
    }

    @Override
    public Started startAfter(UUID tenantId, Year latest, LocalDate end) {
        UUID by = TenantContext.userId().orElse(null);
        FinancialYear next = FinancialYear.open(tenantId, latest.companyId(), by, clock.instant());
        LocalDate start = latest.end().plusDays(1);
        next.update(start, end, start);
        UUID id = years.saveAndFlush(next).getId();
        return new Started(id, years.copySeries(tenantId, latest.id(), id, by, clock.instant()));
    }

    @Override
    public void close(UUID tenantId, UUID id) {
        FinancialYear year = years.findForUpdate(tenantId, id).orElseThrow();
        year.close(TenantContext.userId().orElse(null), clock.instant());
        years.flush();
    }

    @Override
    public void reopen(UUID tenantId, UUID id) {
        FinancialYear year = years.findForUpdate(tenantId, id).orElseThrow();
        year.reopen(TenantContext.userId().orElse(null), clock.instant());
        years.flush();
    }

    private Year year(UUID tenantId, FinancialYear y) {
        return year(y, companies.findByIdAndTenantId(y.getCompanyId(), tenantId).orElseThrow());
    }

    private static Year year(FinancialYear y, Company c) {
        return new Year(y.getId(), y.getCompanyId(), c.getTradeName() == null ? c.getLegalName() : c.getTradeName(),
                y.getStartDate(), y.getEndDate(), y.getStatus(), y.getVersion());
    }
}
