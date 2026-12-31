package com.setupsworks.marunthagam.modules.accounting.dto.request;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

/** The id is the client's, so a repeat changes nothing. */
@Schema(name = "FixedAssetRequest")
public record FixedAssetRequest(UUID id, String name, String assetClass, LocalDate purchaseDate,
        @Schema(type = "string") BigDecimal cost, @Schema(type = "string") BigDecimal salvage, String method,
        @Schema(type = "string") BigDecimal ratePct, String paidFrom) {
}
