package com.setupsworks.marunthagam.modules.sales.dto.response;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "DispatchCheckDetail")
public record DispatchCheckResponse(UUID id, UUID challanId, String challanNo, String challanStatus, String customerName,
        String status, Instant startedAt, Instant completedAt, String completedByName, long version,
        boolean allMatch, List<String> checkers, List<DispatchCheckRowResponse> rows, List<DispatchCheckScanResponse> scans) {
}
