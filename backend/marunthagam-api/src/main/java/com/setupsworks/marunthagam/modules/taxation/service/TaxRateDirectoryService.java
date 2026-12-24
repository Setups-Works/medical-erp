package com.setupsworks.marunthagam.modules.taxation.service;

import java.time.LocalDate;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.catalog.api.TaxRateDirectory;
import com.setupsworks.marunthagam.modules.taxation.repository.HsnRateStore;
import com.setupsworks.marunthagam.modules.taxation.repository.TaxRateStore;
import com.setupsworks.marunthagam.security.TenantContext;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Answers the catalog's GST questions from the tenant's rate master and HSN mapping (read only, no permission check:
 * the caller checks its own). Rates are shown with two decimals.
 */
@Service
public class TaxRateDirectoryService implements TaxRateDirectory {

    /** More HSN codes than a pharmacy carries; past it the person types the code. */
    private static final int MAX_MAPPED = 500;

    private final HsnRateStore hsnRates;
    private final TaxRateStore taxRates;

    TaxRateDirectoryService(HsnRateStore hsnRates, TaxRateStore taxRates) {
        this.hsnRates = hsnRates;
        this.taxRates = taxRates;
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<Rate> forHsn(String hsn, LocalDate on) {
        UUID tenantId = TenantContext.requireTenantId();
        return hsnRates.forHsns(tenantId, List.of(hsn)).stream()
                .filter(r -> !r.validFrom().isAfter(on) && (r.validTo() == null || !r.validTo().isBefore(on)))
                .findFirst()
                .map(r -> new Rate(r.taxRateId(), r.rate().setScale(2), r.cess().setScale(2), r.validFrom(),
                        r.validTo()));
    }

    @Override
    @Transactional(readOnly = true)
    public List<HsnRate> mapped(LocalDate on) {
        return hsnRates.page(TenantContext.requireTenantId(), null, null, true, on, 0, MAX_MAPPED).rows().stream()
                .map(r -> new HsnRate(r.hsn(), new Rate(r.taxRateId(), r.rate().setScale(2), r.cess().setScale(2),
                        r.validFrom(), r.validTo())))
                .toList();
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<Rate> rate(UUID taxRateId) {
        return taxRates.find(TenantContext.requireTenantId(), taxRateId, false).map(TaxRateDirectoryService::rate);
    }

    @Override
    @Transactional(readOnly = true)
    public List<Rate> inForce(LocalDate on) {
        return taxRates.page(TenantContext.requireTenantId(), true, on, 0, 200).rows().stream()
                .map(TaxRateDirectoryService::rate)
                .sorted(Comparator.comparing(Rate::rate).thenComparing(Rate::cess))
                .toList();
    }

    private static Rate rate(TaxRateStore.Row r) {
        return new Rate(r.id(), r.rate().setScale(2), r.cess().setScale(2), r.validFrom(), r.validTo());
    }
}
