package com.setupsworks.marunthagam.modules.sales.dto.response;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "SalesTargetSlab")
public record SalesTargetSlabResponse(String fromPercent, String reward) {
}
