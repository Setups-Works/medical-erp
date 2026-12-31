package com.setupsworks.marunthagam.modules.sales.dto.response;

import java.time.LocalDate;

import io.swagger.v3.oas.annotations.media.Schema;

/** What settling the period would record. {@code openClaims} above 0 blocks it. */
@Schema(name = "SubStockistSettlementPreview")
public record SubStockistSettlementPreviewResponse(LocalDate from, LocalDate to, String secondaryValue, String commissionPercent, String commissionAmount,
        int claimsCount, String claimsCredited, int openClaims) {
}
