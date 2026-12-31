package com.setupsworks.marunthagam.modules.accounting.dto.request;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

/** The id is the client's, so a repeat changes nothing. */
@Schema(name = "TaxDeductionRequest")
public record TaxDeductionRequest(UUID id, UUID sectionId, UUID ledgerId, LocalDate date,
        @Schema(type = "string") BigDecimal amount) {
}
