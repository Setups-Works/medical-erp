package com.setupsworks.marunthagam.modules.sales.dto.response;

import java.util.List;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "PosRepeatWalkIns")
public record PosRepeatWalkInsResponse(List<PosRepeatWalkInResponse> items) {
}
