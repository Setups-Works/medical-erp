package com.setupsworks.marunthagam.modules.sales.dto.request;

import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Size;

@Schema(name = "QuotationLineRequest")
public record QuotationLineRequest(UUID itemId, @Size(max = 20) String qty, @Size(max = 20) String looseQty, @Size(max = 10) String discountPct) {
}
