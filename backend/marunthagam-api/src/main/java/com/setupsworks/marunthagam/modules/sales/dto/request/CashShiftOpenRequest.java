package com.setupsworks.marunthagam.modules.sales.dto.request;

import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Size;

@Schema(name = "CashShiftOpenRequest")
public record CashShiftOpenRequest(UUID branchId, @Size(max = 14) String openingFloat) {
}
