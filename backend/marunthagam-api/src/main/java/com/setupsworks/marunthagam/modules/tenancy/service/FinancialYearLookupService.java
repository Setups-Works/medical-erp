package com.setupsworks.marunthagam.modules.tenancy.service;

import java.time.LocalDate;
import java.util.Optional;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.tenancy.api.FinancialYearLookup;
import com.setupsworks.marunthagam.modules.tenancy.repository.FinancialYearRepository;
import com.setupsworks.marunthagam.security.TenantContext;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
class FinancialYearLookupService implements FinancialYearLookup {

    private final FinancialYearRepository years;

    FinancialYearLookupService(FinancialYearRepository years) {
        this.years = years;
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<FinancialYearRef> forBranchOn(UUID branchId, LocalDate date) {
        return years.findForBranchOn(TenantContext.requireTenantId(), branchId, date)
                .map(y -> new FinancialYearRef(y.getId(), y.getStartDate(), y.getEndDate()));
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<LocalDate> latestStart(UUID tenantId, LocalDate day) {
        return years.findLatestStart(tenantId, day);
    }
}
