package com.setupsworks.marunthagam.modules.sales.dto.request;

import java.math.BigDecimal;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "SchemeSettleRequest")
public record SchemeSettleRequest(BigDecimal received, String reference) {
}
