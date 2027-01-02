package com.setupsworks.marunthagam.modules.purchase.dto.request;

import com.setupsworks.marunthagam.modules.purchase.domain.PurchaseOrderRules;

import io.swagger.v3.oas.annotations.media.Schema;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

@Schema(name = "PurchaseOrderCancelRequest")
public record PurchaseOrderCancelRequest(@NotNull @Size(max = PurchaseOrderRules.REASON_MAX) String reason) {
}
