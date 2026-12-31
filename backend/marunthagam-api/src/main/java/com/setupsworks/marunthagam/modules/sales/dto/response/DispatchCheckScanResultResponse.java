package com.setupsworks.marunthagam.modules.sales.dto.response;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "DispatchCheckScanResult")
public record DispatchCheckScanResultResponse(DispatchCheckResponse check, DispatchCheckScanResponse scan, String outcome, String message) {
}
