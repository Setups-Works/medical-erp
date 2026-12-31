package com.setupsworks.marunthagam.modules.taxation.dto.response;

import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

/** Percentages are strings ("7.50") so no client rounds them; {@code inUse} = HSN mappings using the rate. */
@Schema(name = "TaxRate")
public record TaxRateResponse(UUID id, String rate, String cess, LocalDate validFrom, LocalDate validTo, long inUse,
        Instant updatedAt, long version) {
}
