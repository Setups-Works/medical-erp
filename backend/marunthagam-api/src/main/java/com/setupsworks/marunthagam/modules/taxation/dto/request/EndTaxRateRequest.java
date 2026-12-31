package com.setupsworks.marunthagam.modules.taxation.dto.request;

import java.time.LocalDate;

import io.swagger.v3.oas.annotations.media.Schema;

import jakarta.validation.constraints.NotNull;

@Schema(name = "TaxRateEndDateRequest")
public record EndTaxRateRequest(@NotNull LocalDate validTo) {
}
