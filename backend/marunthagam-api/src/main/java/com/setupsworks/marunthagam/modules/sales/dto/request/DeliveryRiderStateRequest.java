package com.setupsworks.marunthagam.modules.sales.dto.request;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "DeliveryRiderState")
public record DeliveryRiderStateRequest(boolean active) {
}
