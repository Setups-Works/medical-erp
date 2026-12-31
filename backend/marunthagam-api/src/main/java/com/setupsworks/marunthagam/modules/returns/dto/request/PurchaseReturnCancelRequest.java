package com.setupsworks.marunthagam.modules.returns.dto.request;

import com.setupsworks.marunthagam.modules.returns.domain.PurchaseReturnRules;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

@Schema(name = "PurchaseReturnCancelRequest")
public record PurchaseReturnCancelRequest(
        @NotNull @Size(min = 1, max = PurchaseReturnRules.CANCEL_REASON_MAX) String reason) {
}
