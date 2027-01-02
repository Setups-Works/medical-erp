package com.setupsworks.marunthagam.modules.purchase.dto.request;

import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

@Schema(name = "PurchaseEntryLineRequest")
public record PurchaseEntryLineRequest(@NotNull(message = "Choose a medicine.") UUID itemId,
        @NotBlank(message = "Enter the batch number.") @Size(max = 40) String batchNo,
        @NotBlank(message = "Enter the expiry.") @Size(max = 7) String expiry,
        @NotBlank(message = "Enter the quantity.") @Size(max = 14) String qty, @Size(max = 14) String freeQty,
        @NotBlank(message = "Enter the rate.") @Size(max = 14) String rate,
        @NotBlank(message = "Enter the MRP.") @Size(max = 14) String mrp, @Size(max = 14) String ptr,
        @Size(max = 14) String pts, @Size(max = 14) String sellingRate, @Size(max = 6) String schemePct,
        @Size(max = 6) String discountPct, @Size(max = 6) String cashDiscountPct,
        @Size(max = 6) String specialDiscountPct) {

}
