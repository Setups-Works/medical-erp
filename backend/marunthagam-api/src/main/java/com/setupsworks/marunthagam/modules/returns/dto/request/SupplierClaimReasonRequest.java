package com.setupsworks.marunthagam.modules.returns.dto.request;

import com.setupsworks.marunthagam.modules.returns.domain.SupplierClaimRules;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

@Schema(name = "SupplierClaimReasonRequest")
public record SupplierClaimReasonRequest(
        @NotNull @Size(min = 1, max = SupplierClaimRules.REASON_MAX) String reason) {
}
