package com.setupsworks.marunthagam.modules.sales.dto.response;

import java.time.LocalDate;
import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "PosBill")
public record PosBillResponse(UUID id, String docNo, LocalDate docDate, String grandTotal, String tendered,
        String changeDue, String paymentLabel, boolean replayed) {
}
