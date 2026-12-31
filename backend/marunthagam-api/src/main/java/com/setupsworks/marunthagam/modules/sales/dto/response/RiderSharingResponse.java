package com.setupsworks.marunthagam.modules.sales.dto.response;

import java.util.List;

import io.swagger.v3.oas.annotations.media.Schema;

/** {@code ordersOut} 0: nothing to share now. */
@Schema(name = "RiderSharing")
public record RiderSharingResponse(String businessName, String riderName, List<Long> ordersOut, boolean sharing, long refreshSeconds) {
}
