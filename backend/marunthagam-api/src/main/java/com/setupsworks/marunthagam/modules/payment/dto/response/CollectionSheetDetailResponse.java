package com.setupsworks.marunthagam.modules.payment.dto.response;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "CollectionSheetDetail")
public record CollectionSheetDetailResponse(UUID id, UUID branchId, String branchName, String docNo,
        LocalDate sheetDate, UUID salesmanId, String salesmanName, String notes, String status, Instant closedAt,
        Instant cancelledAt, String cancelReason, String assigned, String collected, String remaining, long version,
        List<Line> lines, List<Entry> entries) {

    @Schema(name = "CollectionSheetLine")
    public record Line(UUID id, int lineNo, UUID customerId, String customerName, UUID invoiceId, String invoiceNo,
            LocalDate invoiceDate, LocalDate dueDate, String assigned, String collected, String remaining) {
    }

    @Schema(name = "CollectionSheetEntry")
    public record Entry(UUID id, UUID lineId, String invoiceNo, String customerName, String amount,
            LocalDate collectedOn, String reference, String note, UUID recordedBy, String recordedByName) {
    }
}
