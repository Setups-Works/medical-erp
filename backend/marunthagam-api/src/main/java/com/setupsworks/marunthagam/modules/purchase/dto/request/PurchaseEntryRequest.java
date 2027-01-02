package com.setupsworks.marunthagam.modules.purchase.dto.request;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import jakarta.validation.Valid;

@Schema(name = "PurchaseEntryRequest")
public record PurchaseEntryRequest(@NotNull(message = "Choose a supplier.") UUID supplierId, UUID branchId,
        @NotBlank(message = "Enter the supplier's invoice number.") @Size(max = 40) String supplierInvoiceNo,
        @NotNull(message = "Enter the invoice date.") LocalDate supplierInvoiceDate,
        @Size(max = 500) String notes, @Size(max = 12) String freight, @Size(max = 12) String otherCharges,
        @NotEmpty(message = "Add at least one line.") @Size(max = 500) List<@Valid PurchaseEntryLineRequest> lines) {
}
