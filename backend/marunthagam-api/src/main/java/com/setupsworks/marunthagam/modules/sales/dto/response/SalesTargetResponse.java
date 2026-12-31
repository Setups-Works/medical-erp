package com.setupsworks.marunthagam.modules.sales.dto.response;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.sales.domain.IncentiveType;
import com.setupsworks.marunthagam.modules.sales.domain.TargetMeasure;
import com.setupsworks.marunthagam.modules.sales.domain.TargetScope;
import com.setupsworks.marunthagam.modules.sales.domain.TargetState;

import io.swagger.v3.oas.annotations.media.Schema;

/** Money and packs are decimal text. {@code incentive} is null when the target pays none; before the last day it is the figure so far. */
@Schema(name = "SalesTarget")
public record SalesTargetResponse(UUID id, TargetScope scope, String name, UUID salesmanId, String salesmanName, UUID branchId, String branchName,
        TargetMeasure measure, String target, LocalDate from, LocalDate to, TargetState state, String achieved, String percent,
        boolean reached, String netSales, IncentiveType incentiveType, List<SalesTargetSlabResponse> slabs, String incentive, String notes, long version) {
}
