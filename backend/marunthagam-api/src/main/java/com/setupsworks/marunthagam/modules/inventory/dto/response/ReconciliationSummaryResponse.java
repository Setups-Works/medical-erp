package com.setupsworks.marunthagam.modules.inventory.dto.response;

import java.time.Instant;

import io.swagger.v3.oas.annotations.media.Schema;

/** {@code lastRunAt} / {@code lastRunStatus} are null until a run exists. */
@Schema(name = "ReconciliationSummary")
public record ReconciliationSummaryResponse(long batchesChecked, long driftCount, Instant lastRunAt,
        String lastRunStatus) {
}
