package com.setupsworks.marunthagam.modules.purchase.dto.response;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "GrnCheckScanResult")
public record GrnCheckScanResultResponse(GrnCheckDetailResponse check, GrnCheckScanResponse scan, String outcome, String message) {
}
