package com.setupsworks.marunthagam.modules.inventory.dto.response;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "FastMovingFlow")
public record FastMovingFlowResponse(String openingValue, String inValue, String outValue, String closingValue) {
}
