package com.setupsworks.marunthagam.modules.sales.dto.request;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "CashShiftCountRequest")
public record CashShiftCountRequest(Integer denomination, Integer count) {
}
