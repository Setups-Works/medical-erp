package com.setupsworks.marunthagam.modules.returns.dto.response;

import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "ReturnInspectionLine")
public record ReturnInspectionLineResponse(UUID lineId, long version, int lineNo, UUID returnId, String returnNo, LocalDate returnDate,
        String returnStatus, UUID branchId, String branchName, String customerName, String salesInvoiceNo,
        UUID itemId, String itemName, String batchNo, LocalDate batchExpiry, String qty, String restockState,
        String inspectionResult, Instant inspectedAt, UUID inspectedBy, String inspectedByName,
        String inspectionNote, boolean canInspect) {
}
