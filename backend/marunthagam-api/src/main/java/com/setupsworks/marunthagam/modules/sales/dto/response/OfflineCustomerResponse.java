package com.setupsworks.marunthagam.modules.sales.dto.response;

import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

/** {@code creditLeft} null: no limit. {@code maxDiscountPct} null: no cap of their own. */
@Schema(name = "OfflineCustomer")
public record OfflineCustomerResponse(UUID id, String name, String phone, String creditLeft, String maxDiscountPct) {
}
