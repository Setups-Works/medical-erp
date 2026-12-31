package com.setupsworks.marunthagam.modules.sales.dto.response;

import java.util.List;
import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "EwayReadiness")
public record EwayReadinessResponse(UUID invoiceId, String docNo, String value, boolean aboveThreshold, boolean hasLiveBill, List<String> missing, boolean canPrepare, String threshold, String vehicleHint, String transporterHint, String lrNo) {
}
