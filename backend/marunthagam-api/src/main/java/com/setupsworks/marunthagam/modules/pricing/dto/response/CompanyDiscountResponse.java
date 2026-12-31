package com.setupsworks.marunthagam.modules.pricing.dto.response;

import java.time.LocalDate;
import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "CompanyDiscount")
public record CompanyDiscountResponse(UUID id, UUID manufacturerId, String manufacturerName, UUID priceListId,
        String priceListName, String discountPct, LocalDate validFrom, LocalDate validTo, boolean active, long version) {
}
