package com.setupsworks.marunthagam.modules.returns.dto.response;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "SalesReturnReasonOption")
public record SalesReturnReasonResponse(String code, String label) {
}
