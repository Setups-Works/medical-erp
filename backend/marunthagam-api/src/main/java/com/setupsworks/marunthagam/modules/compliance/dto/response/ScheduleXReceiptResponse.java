package com.setupsworks.marunthagam.modules.compliance.dto.response;

import java.math.BigDecimal;
import java.time.LocalDate;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "ScheduleXReceipt")
public record ScheduleXReceiptResponse(LocalDate date, String supplier, String invoiceNumber, String drugName, String batchNo,
        BigDecimal quantity) {
}
