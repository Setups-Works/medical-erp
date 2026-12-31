package com.setupsworks.marunthagam.modules.taxation.dto.request;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.taxation.domain.RateChangeRules;
import com.setupsworks.marunthagam.modules.taxation.domain.TaxRules;

import io.swagger.v3.oas.annotations.media.Schema;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/** Limits follow hsn_rate_change (V202612051000). HSNs are trimmed by the service. */
@Schema(name = "RateChangeRequest")
public record RateChangeRequest(
        @NotNull @Size(min = 1, max = RateChangeRules.MAX_HSNS, message = "Choose 1 to 200 HSN codes.")
        List<@NotNull @Pattern(regexp = "\\s*" + "[0-9]{4}([0-9]{2}){0,2}" + "\\s*", message = TaxRules.HSN_MESSAGE) String> hsns,
        @NotNull UUID taxRateId,
        @NotNull LocalDate effectiveFrom,
        @Size(max = RateChangeRules.NOTES_MAX, message = "Keep notes to 200 characters.") String notes) {
}
