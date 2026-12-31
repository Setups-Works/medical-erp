package com.setupsworks.marunthagam.modules.sales.dto.request;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "SchemeClaimRequest")
public record SchemeClaimRequest(UUID id, UUID manufacturerId, LocalDate from, LocalDate to, BigDecimal claimed) {
}
