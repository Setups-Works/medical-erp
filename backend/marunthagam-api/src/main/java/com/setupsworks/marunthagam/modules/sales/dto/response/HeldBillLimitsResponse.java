package com.setupsworks.marunthagam.modules.sales.dto.response;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "HeldBillLimits")
public record HeldBillLimitsResponse(int maxLines, int maxOpenPerBranch) {
}
