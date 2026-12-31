package com.setupsworks.marunthagam.modules.sales.dto.response;

import java.util.List;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "SalesTargetOptions")
public record SalesTargetOptionsResponse(List<SalesTargetChoiceResponse> salesmen, List<SalesTargetChoiceResponse> branches, List<String> areas) {
}
