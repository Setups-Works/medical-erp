package com.setupsworks.marunthagam.modules.returns.dto.response;

import java.util.List;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "ReturnInspectionOptions")
public record ReturnInspectionOptionsResponse(List<ReturnInspectionResultResponse> results, int noteMaxLength, List<String> statuses) {
}
