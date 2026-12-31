package com.setupsworks.marunthagam.modules.taxation.service;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.util.List;

import com.setupsworks.marunthagam.modules.catalog.api.TaxRateDirectory;
import com.setupsworks.marunthagam.modules.taxation.domain.TaxRules;
import com.setupsworks.marunthagam.modules.taxation.dto.response.HsnGstLookupResponse;
import com.setupsworks.marunthagam.modules.taxation.dto.response.HsnGstSuggestionResponse;
import com.setupsworks.marunthagam.modules.taxation.repository.HsnGstReferenceRepository;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * "Fetch GST" for an HSN code: Marunthagam's list of pharmacy rates plus the business's own rate for that exact code today.
 * Writes nothing; saving goes through the tax rate and HSN rate endpoints, which check permission and audit.
 */
@Service
public class HsnGstLookupService {

    private final HsnGstReferenceRepository reference;
    private final TaxRateDirectory taxRates;
    private final Clock clock;

    HsnGstLookupService(HsnGstReferenceRepository reference, TaxRateDirectory taxRates,
            Clock clock) {
        this.reference = reference;
        this.taxRates = taxRates;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public HsnGstLookupResponse lookup(String hsn) {
        LocalDate today = LocalDate.now(clock);
        List<HsnGstSuggestionResponse> suggestions = reference.closest(hsn, today).stream().map(r -> {
            String half = TaxRules.show(r.getRate().divide(BigDecimal.valueOf(2)));
            String full = TaxRules.show(r.getRate());
            return new HsnGstSuggestionResponse(r.getHsn(), r.getAppliesTo(), full, half, half, full, r.getEffectiveFrom());
        }).toList();
        var yours = taxRates.forHsn(hsn, today);
        return new HsnGstLookupResponse(hsn, suggestions, yours.map(y -> TaxRules.show(y.rate())).orElse(null),
                yours.map(y -> TaxRules.show(y.cess())).orElse(null));
    }
}
