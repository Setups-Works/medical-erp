package com.setupsworks.marunthagam.modules.sales.dto.response;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "ChallanUnassigned")
public record ChallanUnassignedResponse(int lineNo, String itemCode, String itemName, String qty) {
}
