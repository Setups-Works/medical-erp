package com.setupsworks.marunthagam.modules.sales.dto.response;

import io.swagger.v3.oas.annotations.media.Schema;

/** The rate on the customer's price list; both null when the group has no active list or the medicine is not on it. */
@Schema(name = "CustomerRate")
public record SalesCustomerRateResponse(String priceListName, String rate, String companyDiscountPct, String source) {
}
