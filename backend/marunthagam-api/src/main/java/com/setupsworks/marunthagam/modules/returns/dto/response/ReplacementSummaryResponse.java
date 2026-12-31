package com.setupsworks.marunthagam.modules.returns.dto.response;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "ReplacementSummary")
public record ReplacementSummaryResponse(long open, long fulfilled, long cancelled, String pendingQty) {
}
