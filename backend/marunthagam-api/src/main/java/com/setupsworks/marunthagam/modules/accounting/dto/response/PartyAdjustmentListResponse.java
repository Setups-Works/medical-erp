package com.setupsworks.marunthagam.modules.accounting.dto.response;

import java.util.List;

import io.swagger.v3.oas.annotations.media.Schema;

/** {@code enabled}: whether the kind asked for is switched on, so a screen can hide what is off. */
@Schema(name = "PartyAdjustmentList")
public record PartyAdjustmentListResponse(List<PartyAdjustmentResponse> items, boolean enabled) {
}
