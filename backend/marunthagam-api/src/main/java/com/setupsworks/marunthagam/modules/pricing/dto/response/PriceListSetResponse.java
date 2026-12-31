package com.setupsworks.marunthagam.modules.pricing.dto.response;

import java.util.List;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "PriceListSet")
public record PriceListSetResponse(List<PriceListResponse> priceLists) {
}
