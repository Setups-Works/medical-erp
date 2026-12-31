package com.setupsworks.marunthagam.modules.sales.dto.request;

import com.setupsworks.marunthagam.modules.sales.domain.DeliveryChallanRules;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

@Schema(name = "DeliveryChallanCancelRequest")
public record DeliveryChallanCancelRequest(@NotNull @Size(max = DeliveryChallanRules.REASON_MAX) String reason) {
}
