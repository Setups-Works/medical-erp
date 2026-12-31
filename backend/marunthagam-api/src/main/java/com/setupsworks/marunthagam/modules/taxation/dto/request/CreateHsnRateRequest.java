package com.setupsworks.marunthagam.modules.taxation.dto.request;

import java.time.LocalDate;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.taxation.domain.TaxRules;

import io.swagger.v3.oas.annotations.media.Schema;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;

/** Limits follow hsn_tax (V202612021100). The HSN is trimmed by the service. */
@Schema(name = "NewHsnRateRequest")
public record CreateHsnRateRequest(
        @NotNull @Pattern(regexp = "\\s*" + "[0-9]{4}([0-9]{2}){0,2}" + "\\s*", message = TaxRules.HSN_MESSAGE) String hsn,
        @NotNull UUID taxRateId,
        @NotNull LocalDate validFrom,
        LocalDate validTo) {
}
