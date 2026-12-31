package com.setupsworks.marunthagam.modules.taxation.dto.response;

import java.util.List;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "HsnSummaryOptions")
public record HsnSummaryOptionsResponse(int maxDays, List<HsnCompanyOptionResponse> companies, List<HsnBranchOptionResponse> branches) {
}
