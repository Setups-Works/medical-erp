package com.setupsworks.marunthagam.modules.sales.dto.response;

import java.time.LocalDate;
import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "SchemeClaim")
public record SchemeClaimResponse(UUID id, String manufacturerName, LocalDate from, LocalDate to, String claimed, String received, String difference,
        String reference, String status) {
}
