package com.setupsworks.marunthagam.modules.returns.dto.response;

import java.time.LocalDate;
import java.util.List;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "NoBillGoodsPage")
public record NoBillGoodsPageResponse(List<NoBillGoodsResponse> items, LocalDate soldSince, int limit) {
}
