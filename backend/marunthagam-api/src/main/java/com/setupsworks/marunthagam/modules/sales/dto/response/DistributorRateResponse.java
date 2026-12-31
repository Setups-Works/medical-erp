package com.setupsworks.marunthagam.modules.sales.dto.response;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "DistributorRate")
public record DistributorRateResponse(String source, String ruleDescription, String priceListName, String rate, String mrp, String cost, String manufacturerName, String companyDiscountPct) {
}
