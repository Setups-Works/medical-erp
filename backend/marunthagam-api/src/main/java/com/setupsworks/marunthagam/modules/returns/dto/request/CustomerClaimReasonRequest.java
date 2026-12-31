package com.setupsworks.marunthagam.modules.returns.dto.request;

import com.setupsworks.marunthagam.modules.returns.domain.SupplierClaimRules;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

@Schema(name = "CustomerClaimReasonRequest")
public record CustomerClaimReasonRequest(
        @NotNull @Size(min = 1, max = SupplierClaimRules.REASON_MAX) String reason) {
}
