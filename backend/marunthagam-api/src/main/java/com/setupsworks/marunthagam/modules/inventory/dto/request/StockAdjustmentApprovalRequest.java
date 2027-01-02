package com.setupsworks.marunthagam.modules.inventory.dto.request;

import io.swagger.v3.oas.annotations.media.Schema;

import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

@Schema(name = "StockAdjustmentApproval")
public record StockAdjustmentApprovalRequest(@Size(max = 200) @Pattern(regexp = "[^\\p{Cntrl}]*") String decisionNote) {
}
