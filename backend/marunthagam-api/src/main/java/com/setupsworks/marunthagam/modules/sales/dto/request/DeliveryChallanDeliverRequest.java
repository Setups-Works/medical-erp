package com.setupsworks.marunthagam.modules.sales.dto.request;

import com.setupsworks.marunthagam.modules.sales.domain.DeliveryChallanRules;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

@Schema(name = "DeliveryChallanDeliverRequest")
public record DeliveryChallanDeliverRequest(@NotNull @Size(min = 1, max = DeliveryChallanRules.RECEIVED_BY_MAX) String receivedBy) {
}
