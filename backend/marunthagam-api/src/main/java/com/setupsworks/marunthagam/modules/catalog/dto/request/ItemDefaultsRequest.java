package com.setupsworks.marunthagam.modules.catalog.dto.request;

import java.util.List;
import java.util.UUID;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/** Price and stock defaults of a new medicine (PRC-12, PRC-13, CAT-27); percentages are decimal text. */
public record ItemDefaultsRequest(@Size(max = 10) String purchaseDiscountPct, @Size(max = 10) String saleDiscountPct,
        @Size(max = 10) String maxDiscountPct, @Size(max = 10) String minMarkupPct,
        @Size(max = 10) String maxMarkupPct, @Size(max = 10) String commissionPct,
        @Min(value = 0, message = "Enter a lead time from 0 to 365 days.")
        @Max(value = 365, message = "Enter a lead time from 0 to 365 days.") Integer leadTimeDays,
        @Size(max = 5, message = "Choose up to 5 different suppliers.") List<@NotNull UUID> preferredSupplierIds,
        UUID defaultInWarehouseId, UUID defaultOutWarehouseId) {
}
