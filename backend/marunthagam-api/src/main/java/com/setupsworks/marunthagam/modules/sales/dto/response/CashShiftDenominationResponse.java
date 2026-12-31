package com.setupsworks.marunthagam.modules.sales.dto.response;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "CashShiftDenomination")
public record CashShiftDenominationResponse(int value, String label) {
}
