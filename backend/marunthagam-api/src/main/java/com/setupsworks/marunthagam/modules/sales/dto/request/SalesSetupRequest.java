package com.setupsworks.marunthagam.modules.sales.dto.request;

import java.math.BigDecimal;
import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.Size;

@Schema(name = "SalesSetupRequest")
public record SalesSetupRequest(@Size(max = 10) String rateLevel, UUID routeId, UUID salesmanId, UUID agentId,
        @DecimalMin("0") @DecimalMax("100") @Digits(integer = 3, fraction = 2) BigDecimal salesmanCommissionPercent,
        @DecimalMin("0") @DecimalMax("100") @Digits(integer = 3, fraction = 2) BigDecimal agentCommissionPercent) {
}
