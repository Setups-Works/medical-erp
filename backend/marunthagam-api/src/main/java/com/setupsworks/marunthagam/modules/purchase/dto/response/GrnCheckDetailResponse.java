package com.setupsworks.marunthagam.modules.purchase.dto.response;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "GrnCheckDetail")
public record GrnCheckDetailResponse(UUID id, UUID receiptId, String receiptNo, String receiptStatus, String supplierName,
        String status, Instant startedAt, Instant completedAt, String completedByName, long version,
        boolean allMatch, List<String> checkers, List<GrnCheckRowResponse> rows, List<GrnCheckScanResponse> scans,
        List<GrnCheckRackResponse> racks) {
}
