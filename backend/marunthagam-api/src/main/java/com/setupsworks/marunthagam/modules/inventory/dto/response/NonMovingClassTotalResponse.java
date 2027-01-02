package com.setupsworks.marunthagam.modules.inventory.dto.response;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "NonMovingClassTotal")
public record NonMovingClassTotalResponse(long rows, String value) {
}
