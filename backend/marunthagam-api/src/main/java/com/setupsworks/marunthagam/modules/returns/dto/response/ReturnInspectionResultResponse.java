package com.setupsworks.marunthagam.modules.returns.dto.response;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "ReturnInspectionResultOption")
public record ReturnInspectionResultResponse(String code, String label, String restockState) {
}
