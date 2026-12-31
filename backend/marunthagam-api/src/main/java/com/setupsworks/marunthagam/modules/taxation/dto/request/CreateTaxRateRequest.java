package com.setupsworks.marunthagam.modules.taxation.dto.request;

import java.time.LocalDate;

import com.setupsworks.marunthagam.modules.taxation.domain.TaxRules;

import io.swagger.v3.oas.annotations.media.Schema;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;

/** Limits follow tax_rate (V202612021100); cess is optional and means 0 when missing. */
@Schema(name = "NewTaxRateRequest")
public record CreateTaxRateRequest(
        @NotNull @Pattern(regexp = TaxRules.PERCENT_PATTERN, message = TaxRules.PERCENT_MESSAGE) String rate,
        @Pattern(regexp = TaxRules.PERCENT_PATTERN, message = TaxRules.PERCENT_MESSAGE) String cess,
        @NotNull LocalDate validFrom,
        LocalDate validTo) {
}
