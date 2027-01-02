package com.setupsworks.marunthagam.modules.inventory.dto.request;

import java.time.YearMonth;
import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

import jakarta.validation.constraints.NotNull;

@Schema(name = "StockStatementEmailRequest")
public record StockStatementEmailRequest(YearMonth month, @NotNull UUID manufacturerId, UUID branchId) {
}
