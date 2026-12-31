package com.setupsworks.marunthagam.modules.accounting.dto.response;

import java.time.LocalDate;
import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "CommissionVoucher")
public record CommissionVoucherResponse(UUID id, int number, String payeeType, String payeeName, LocalDate date,
        LocalDate from, LocalDate to, String baseAmount, String percent, String commission, String tdsPercent,
        String tdsAmount, String payable, String status, String side) {
}
