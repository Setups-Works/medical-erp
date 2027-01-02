package com.setupsworks.marunthagam.modules.purchase.dto.response;

import io.swagger.v3.oas.annotations.media.Schema;

/** A line that breaks the supplier's rate contract: what was promised against what the bill says. */
@Schema(name = "Deviation")
public record RateDeviationResponse(int lineNo, String kind, String expected, String actual) {
}
