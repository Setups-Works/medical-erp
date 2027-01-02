package com.setupsworks.marunthagam.modules.inventory.dto.response;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "FastMovingClassTotal")
public record FastMovingClassTotalResponse(String abc, long items, String value) {
}
