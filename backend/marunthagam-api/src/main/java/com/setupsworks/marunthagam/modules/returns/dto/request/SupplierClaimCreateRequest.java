package com.setupsworks.marunthagam.modules.returns.dto.request;

import java.util.List;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.returns.domain.SupplierClaimRules;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/** Limits follow supplier_claim (V202612081000); the number of lines is configuration, checked in the service. */
@Schema(name = "SupplierClaimCreateRequest")
public record SupplierClaimCreateRequest(
        @NotNull UUID supplierId,
        @Schema(description = "Leave out when you work at one branch only") UUID branchId,
        @NotNull @Size(min = 1, max = 30) @Schema(description = "A code from the claim types in /options, e.g. EXPIRY")
        String claimType,
        @Size(max = SupplierClaimRules.NOTES_MAX) String notes,
        @NotEmpty @Valid List<SupplierClaimLineRequest> lines) {
}
