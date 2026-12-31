package com.setupsworks.marunthagam.modules.sales.dto.response;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "CashShiftCount")
public record CashShiftCountResponse(int denomination, int notes, String amount) {
}
