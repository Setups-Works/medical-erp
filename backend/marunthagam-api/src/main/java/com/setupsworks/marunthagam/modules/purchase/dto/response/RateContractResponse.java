package com.setupsworks.marunthagam.modules.purchase.dto.response;

import java.time.LocalDate;
import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "ContractView")
public record RateContractResponse(UUID id, UUID supplierId, UUID itemId, String itemCode, String itemName,
        String agreedRate, String discountPct, String schemeBuy, String schemeFree, Integer creditDays,
        LocalDate validFrom, LocalDate validTo, String notes, long version) {
}
