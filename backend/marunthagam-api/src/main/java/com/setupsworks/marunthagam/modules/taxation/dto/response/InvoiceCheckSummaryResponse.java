package com.setupsworks.marunthagam.modules.taxation.dto.response;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "Summary")
public record InvoiceCheckSummaryResponse(long checked, long withErrors, long warningsOnly, long clean) {
}
