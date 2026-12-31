package com.setupsworks.marunthagam.modules.returns.dto.response;

import java.time.LocalDate;
import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "DebitNoteSummary")
public record DebitNoteSummaryResponse(UUID id, String branchName, String docNo, LocalDate docDate, UUID supplierId,
        String supplierName, String returnDocNo, String status, String grandTotal) {
}
