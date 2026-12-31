package com.setupsworks.marunthagam.modules.compliance.dto.response;

import java.math.BigDecimal;
import java.time.LocalDate;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "ControlledStockRow")
public record ControlledStockRowResponse(LocalDate date, String branch, String item, String schedule, String batchNo, String type,
        String docNo, BigDecimal inward, BigDecimal outward, BigDecimal balance) {
}
