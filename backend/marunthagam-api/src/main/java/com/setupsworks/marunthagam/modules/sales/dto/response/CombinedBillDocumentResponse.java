package com.setupsworks.marunthagam.modules.sales.dto.response;

import java.time.LocalDate;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "CombinedBillDocument")
public record CombinedBillDocumentResponse(String docNo, LocalDate date, String taxable, String tax, String total) {
}
