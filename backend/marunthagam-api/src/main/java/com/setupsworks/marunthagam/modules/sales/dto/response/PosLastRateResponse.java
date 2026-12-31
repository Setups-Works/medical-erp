package com.setupsworks.marunthagam.modules.sales.dto.response;

import java.time.LocalDate;
import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "PosLastRate")
public record PosLastRateResponse(UUID itemId, String rate, String discountPct, String docNo, LocalDate docDate) {
}
