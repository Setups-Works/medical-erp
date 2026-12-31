package com.setupsworks.marunthagam.modules.sales.dto.request;

import com.setupsworks.marunthagam.modules.sales.domain.SubStockistRules;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

@Schema(name = "SubStockistCancelRequest")
public record SubStockistCancelRequest(@NotBlank @Size(max = SubStockistRules.REASON_MAX) String reason) {
}
