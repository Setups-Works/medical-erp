package com.setupsworks.marunthagam.modules.taxation.dto.response;

import java.util.List;

import io.swagger.v3.oas.annotations.media.Schema;

/** Money is a decimal string at 4 dp, as stored (API_GUIDELINES.md: never a JSON number). */
@Schema(name = "InvoiceCheckDetail")
public record InvoiceCheckDetailResponse(InvoiceCheckResponse invoice, String cgstTotal, String sgstTotal, String igstTotal,
        String cessTotal, String roundOff, List<LineCheckResponse> lines) {
}
