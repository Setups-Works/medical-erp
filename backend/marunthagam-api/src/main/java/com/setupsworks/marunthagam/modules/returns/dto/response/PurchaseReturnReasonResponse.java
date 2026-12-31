package com.setupsworks.marunthagam.modules.returns.dto.response;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "ReasonOption")
public record PurchaseReturnReasonResponse(String code, String label) {
}
