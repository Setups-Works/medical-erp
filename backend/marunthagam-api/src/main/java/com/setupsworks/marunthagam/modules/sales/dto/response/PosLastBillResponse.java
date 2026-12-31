package com.setupsworks.marunthagam.modules.sales.dto.response;

import java.time.LocalDate;
import java.util.List;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "PosLastBill")
public record PosLastBillResponse(String docNo, LocalDate docDate, List<PosLastLineResponse> lines) {
}
