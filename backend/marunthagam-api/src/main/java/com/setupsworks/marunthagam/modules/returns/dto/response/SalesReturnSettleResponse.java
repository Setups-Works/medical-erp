package com.setupsworks.marunthagam.modules.returns.dto.response;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "SalesReturnSettleOption")
public record SalesReturnSettleResponse(String code, String label) {
}
