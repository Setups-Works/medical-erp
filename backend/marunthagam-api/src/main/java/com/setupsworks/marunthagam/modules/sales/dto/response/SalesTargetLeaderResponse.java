package com.setupsworks.marunthagam.modules.sales.dto.response;

import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

/** {@code averagePercent}: the plain average of the salesman's target percents. Equal averages share a rank. */
@Schema(name = "SalesTargetLeader")
public record SalesTargetLeaderResponse(int rank, UUID salesmanId, String name, int targets, int reached, String averagePercent, String incentive) {
}
