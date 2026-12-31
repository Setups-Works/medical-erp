package com.setupsworks.marunthagam.modules.party.dto.response;

import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

/** {@code customers}: how many are in it. */
@Schema(name = "CustomerGroup")
public record CustomerGroupResponse(UUID id, String name, String discountPct, String maxDiscountPct, String creditLimit,
        Integer creditDays, boolean active, long customers, long version, String groupType, UUID priceListId,
        String priceListName) {
}
