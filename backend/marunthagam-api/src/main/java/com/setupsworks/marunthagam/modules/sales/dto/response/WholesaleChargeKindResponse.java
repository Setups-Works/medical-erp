package com.setupsworks.marunthagam.modules.sales.dto.response;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "WholesaleChargeKind")
public record WholesaleChargeKindResponse(String code, String label) {
}
