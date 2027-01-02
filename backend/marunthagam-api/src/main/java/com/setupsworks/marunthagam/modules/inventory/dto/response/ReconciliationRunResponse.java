package com.setupsworks.marunthagam.modules.inventory.dto.response;

import java.time.Instant;
import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

/** {@code trigger} MANUAL or SCHEDULED; {@code status} CLEAN or DRIFT; the requester is null for a scheduled run. */
@Schema(name = "ReconciliationRun")
public record ReconciliationRunResponse(UUID id, String trigger, String status, int batchesChecked, int driftCount,
        Instant startedAt, Instant finishedAt, UUID requestedBy, String requestedByName) {
}
