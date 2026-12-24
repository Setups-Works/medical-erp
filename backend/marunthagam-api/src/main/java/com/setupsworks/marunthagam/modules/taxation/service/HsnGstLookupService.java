package com.setupsworks.marunthagam.modules.taxation.service;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.util.List;

import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.modules.catalog.api.TaxRateDirectory;
import com.setupsworks.marunthagam.modules.taxation.domain.TaxRules;
import com.setupsworks.marunthagam.modules.taxation.repository.HsnGstReferenceStore;
import com.setupsworks.marunthagam.security.PermissionChecker;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * "Fetch GST" for an HSN code: Marunthagam's list of pharmacy rates plus the business's own rate for that exact code today.
 * Writes nothing; saving goes through the tax rate and HSN rate endpoints, which check permission and audit.
 */
@Service
public class HsnGstLookupService {

    public record Suggestion(String hsn, String appliesTo, String rate, String cgst, String sgst, String igst,
            LocalDate effectiveFrom) {
    }

    /** {@code yourRate} / {@code yourCess}: the business's rate for this exact HSN today, absent when it has none. */
    public record HsnGstLookup(String hsn, List<Suggestion> suggestions, String yourRate, String yourCess) {
    }

    private final HsnGstReferenceStore reference;
    private final TaxRateDirectory taxRates;
    private final PermissionChecker permissions;
    private final Clock clock;

    HsnGstLookupService(HsnGstReferenceStore reference, TaxRateDirectory taxRates, PermissionChecker permissions,
            Clock clock) {
        this.reference = reference;
        this.taxRates = taxRates;
        this.permissions = permissions;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public HsnGstLookup lookup(String hsn) {
        // Asked from the medicine form (catalog) and from GST settings (taxation).
        if (!permissions.has(TaxRateService.MANAGE) && !permissions.has("catalog.item.manage")) {
            throw new MarunthagamException(HttpStatus.FORBIDDEN, "COMMON_PERMISSION_DENIED",
                    "You don't have permission to do this.");
        }
        LocalDate today = LocalDate.now(clock);
        List<Suggestion> suggestions = reference.closest(hsn, today).stream().map(r -> {
            String half = TaxRules.show(r.rate().divide(BigDecimal.valueOf(2)));
            String full = TaxRules.show(r.rate());
            return new Suggestion(r.hsn(), r.appliesTo(), full, half, half, full, r.effectiveFrom());
        }).toList();
        var yours = taxRates.forHsn(hsn, today);
        return new HsnGstLookup(hsn, suggestions, yours.map(y -> TaxRules.show(y.rate())).orElse(null),
                yours.map(y -> TaxRules.show(y.cess())).orElse(null));
    }
}
