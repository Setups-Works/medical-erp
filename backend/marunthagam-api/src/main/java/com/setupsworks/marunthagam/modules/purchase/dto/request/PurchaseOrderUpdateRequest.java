package com.setupsworks.marunthagam.modules.purchase.dto.request;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.purchase.domain.PurchaseOrderRules;

import io.swagger.v3.oas.annotations.media.Schema;

import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import jakarta.validation.Valid;

/** The whole draft as it should now be; the branch is fixed because the number belongs to it. */
@Schema(name = "PurchaseOrderUpdateRequest")
public record PurchaseOrderUpdateRequest(
        @NotNull UUID supplierId,
        @Schema(description = "Not before the order date") LocalDate expectedDate,
        @Size(max = PurchaseOrderRules.NOTES_MAX) String notes,
        @NotEmpty @Valid List<PurchaseOrderLineRequest> lines) {
}
