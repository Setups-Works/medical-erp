package com.setupsworks.marunthagam.modules.sales.dto.response;

import java.time.LocalDate;
import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "PendingOrderRow")
public record PendingOrderResponse(UUID id, String docNo, LocalDate docDate, long ageDays, UUID branchId, String branchName, String customerName, long lines, long pendingLines, String ordered, String invoiced,
        String pending, int fulfilledPct, String status, long version) {
}
