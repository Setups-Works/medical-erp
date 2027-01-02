package com.setupsworks.marunthagam.modules.purchase.dto.response;

import java.util.List;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "PurchaseDashboard")
public record PurchaseDashboardResponse(List<PurchaseTileResponse> tiles) {
}
