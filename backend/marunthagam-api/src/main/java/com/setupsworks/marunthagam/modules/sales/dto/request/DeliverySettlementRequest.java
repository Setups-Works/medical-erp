package com.setupsworks.marunthagam.modules.sales.dto.request;

import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;

@Schema(name = "DeliverySettlementRequest")
public record DeliverySettlementRequest(@NotNull UUID riderId, @NotNull @Pattern(regexp = "[0-9]{1,13}(\\.[0-9]{1,4})?") String amount) {
}
