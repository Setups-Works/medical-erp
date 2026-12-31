package com.setupsworks.marunthagam.modules.accounting.dto.response;

import java.time.LocalDate;
import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "TaxDeduction")
public record TaxDeductionResponse(UUID id, String kind, String code, String ledgerName, LocalDate date, String amount,
        String tax) {
}
