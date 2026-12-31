package com.setupsworks.marunthagam.modules.returns.dto.request;

import java.util.List;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.returns.domain.PurchaseReturnRules;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

@Schema(name = "PurchaseReturnCreateRequest")
public record PurchaseReturnCreateRequest(
        @NotNull UUID supplierId,
        @Schema(description = "Leave out when you work at one branch only") UUID branchId,
        @NotNull @Size(min = 1, max = 30) @Schema(description = "A code from the reasons in /options") String reason,
        @Size(max = PurchaseReturnRules.NOTES_MAX) String notes,
        @NotEmpty @Valid List<PurchaseReturnLineRequest> lines,
        @Schema(description = "true: the goods are in damaged stock, not on the shelf") Boolean fromDamaged) {
}
