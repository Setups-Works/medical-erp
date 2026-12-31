package com.setupsworks.marunthagam.modules.accounting.dto.request;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

/** The id is the client's, so a repeat changes nothing. */
@Schema(name = "TaxSectionRequest")
public record TaxSectionRequest(UUID id, String kind, String code, String name,
        @Schema(type = "string") BigDecimal ratePct, @Schema(type = "string") BigDecimal threshold,
        LocalDate effectiveFrom) {
}
