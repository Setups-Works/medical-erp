package com.setupsworks.marunthagam.modules.accounting.dto.response;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "FinancialYears")
public record YearListResponse(LocalDate today, List<YearResponse> items, List<Company> companies) {

    @Schema(name = "YearCompany")
    public record Company(UUID id, String name, boolean canStartNext, String startNextBlocker) {
    }
}
