package com.setupsworks.marunthagam.modules.inventory.dto.response;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "DamagedTotals")
public record DamagedTotalsResponse(String damagedQty, String unclaimedQty, String value) {
}
