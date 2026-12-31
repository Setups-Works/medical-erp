package com.setupsworks.marunthagam.modules.taxation.service;

import java.time.LocalDate;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.setupsworks.marunthagam.common.persistence.Paging;
import com.setupsworks.marunthagam.modules.catalog.api.TaxRateDirectory;
import com.setupsworks.marunthagam.modules.taxation.domain.HsnTax;
import com.setupsworks.marunthagam.modules.taxation.domain.TaxRate;
import com.setupsworks.marunthagam.modules.taxation.repository.HsnTaxRepository;
import com.setupsworks.marunthagam.modules.taxation.repository.TaxRateRepository;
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
    private static final int MAX_RATES = 200;
    private static final UUID ANY = new UUID(0, 0);

    private final HsnTaxRepository codes;
    private final TaxRateRepository taxRates;

    TaxRateDirectoryService(HsnTaxRepository codes, TaxRateRepository taxRates) {
        this.codes = codes;
        this.taxRates = taxRates;
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<Rate> forHsn(String hsn, LocalDate on) {
        UUID tenantId = TenantContext.requireTenantId();
        return codes.findInForce(tenantId, hsn, on).map(h -> rate(h));
    }

    @Override
    @Transactional(readOnly = true)
    public List<HsnRate> mapped(LocalDate on) {
        return codes.findMatching(TenantContext.requireTenantId(), "%", true, ANY, "RUNNING", on, "%", Paging.at(0, MAX_MAPPED))
                .stream().map(h -> new HsnRate(h.getHsn(), rate(h))).toList();
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<Rate> rate(UUID taxRateId) {
        return taxRates.findByTenantIdAndId(TenantContext.requireTenantId(), taxRateId).map(r -> rate(r));
    }

    @Override
    @Transactional(readOnly = true)
    public List<Rate> inForce(LocalDate on) {
        return taxRates.findMatching(TenantContext.requireTenantId(), "RUNNING", on, Paging.at(0, MAX_RATES)).stream()
                .map(r -> rate(r))
                .sorted(Comparator.comparing(Rate::rate).thenComparing(Rate::cess))
                .toList();
    }

    private static Rate rate(TaxRate r) {
        return new Rate(r.getId(), r.getRate().setScale(2), r.getCess().setScale(2), r.getValidFrom(), r.getValidTo());
    }

    /** The rate's own id and figures with the period of the HSN code. */
    private static Rate rate(HsnTax h) {
        TaxRate r = h.getTaxRate();
        return new Rate(r.getId(), r.getRate().setScale(2), r.getCess().setScale(2), h.getValidFrom(), h.getValidTo());
    }
}
