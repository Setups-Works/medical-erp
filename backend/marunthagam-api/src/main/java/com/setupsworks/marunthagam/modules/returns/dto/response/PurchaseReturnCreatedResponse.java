package com.setupsworks.marunthagam.modules.returns.dto.response;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "PurchaseReturnCreated")
public record PurchaseReturnCreatedResponse(PurchaseReturnDetailResponse purchaseReturn, boolean replayed) {
}
