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

/** Limits follow purchase_order (V202612031600); the number of lines is configuration, checked in the service. */
@Schema(name = "PurchaseOrderCreateRequest")
public record PurchaseOrderCreateRequest(
        @NotNull UUID supplierId,
        @Schema(description = "Leave out when you work at one branch only") UUID branchId,
        @Schema(description = "Not before today") LocalDate expectedDate,
        @Size(max = PurchaseOrderRules.NOTES_MAX) String notes,
        @NotEmpty @Valid List<PurchaseOrderLineRequest> lines) {
}
