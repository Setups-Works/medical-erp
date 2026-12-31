package com.setupsworks.marunthagam.modules.sales.dto.request;

import com.setupsworks.marunthagam.modules.sales.domain.SalesOrderRules;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

@Schema(name = "SalesOrderCancelRequest")
public record SalesOrderCancelRequest(@NotNull @Size(max = SalesOrderRules.REASON_MAX) String reason) {
}
