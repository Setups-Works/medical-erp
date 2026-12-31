package com.setupsworks.marunthagam.modules.sales.dto.response;

import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

/**
 * What the new-order screen shows once a customer is picked: their credit position (limit null = none set, so
 * nothing is checked) and their default and maximum discount (PRC-06), which the lines default from and obey.
 */
@Schema(name = "SalesCustomerTerms")
public record SalesCustomerTermsResponse(UUID customerId, String name, String creditLimit, String outstanding,
        String openOrders, String available, String discountPct, String maxDiscountPct, String priceListName) {
}
