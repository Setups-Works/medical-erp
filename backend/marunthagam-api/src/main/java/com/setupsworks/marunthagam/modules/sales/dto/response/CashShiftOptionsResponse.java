package com.setupsworks.marunthagam.modules.sales.dto.response;

import java.util.List;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "CashShiftOptions")
public record CashShiftOptionsResponse(List<CashShiftBranchResponse> branches, List<CashShiftDenominationResponse> denominations, int noteMaxLength, boolean canManage) {
}
