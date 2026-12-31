package com.setupsworks.marunthagam.modules.accounting.dto.request;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

/** The id is the client's, so a repeat changes nothing. */
@Schema(name = "LoanRequest")
public record LoanRequest(UUID id, String lender, LocalDate loanDate, @Schema(type = "string") BigDecimal principal,
        @Schema(type = "string") BigDecimal annualRatePct, Integer months, boolean secured, String account) {
}
