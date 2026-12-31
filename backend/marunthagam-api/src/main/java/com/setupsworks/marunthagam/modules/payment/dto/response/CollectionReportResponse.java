package com.setupsworks.marunthagam.modules.payment.dto.response;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "CollectionReport")
public record CollectionReportResponse(LocalDate from, LocalDate to, List<Row> rows, String assigned, String collected,
        String remaining, int percent) {

    @Schema(name = "CollectionReportRow")
    public record Row(UUID salesmanId, String salesmanName, long sheets, long bills, String assigned, String collected,
            String remaining, int percent) {
    }
}
