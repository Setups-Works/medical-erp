package com.setupsworks.marunthagam.modules.sales.dto.response;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "SalesPrintResult")
public record SalesPrintResultResponse(SalesPrintCopyResponse copy, String verifyToken, int printCount, boolean replayed) {
}
