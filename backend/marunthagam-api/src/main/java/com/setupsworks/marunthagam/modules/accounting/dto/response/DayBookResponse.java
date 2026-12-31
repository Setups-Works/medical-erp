package com.setupsworks.marunthagam.modules.accounting.dto.response;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "DayBookPage")
public record DayBookResponse(LocalDate from, LocalDate to, List<Row> items, List<String> types, String totalAmount,
        int page, int size, long totalItems, int totalPages) {

    @Schema(name = "DayBookRow")
    public record Row(UUID id, LocalDate date, String voucherType, String narration, String sourceType, UUID sourceId,
            String total) {
    }
}
