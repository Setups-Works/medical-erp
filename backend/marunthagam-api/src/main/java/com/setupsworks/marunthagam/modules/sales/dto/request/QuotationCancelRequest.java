package com.setupsworks.marunthagam.modules.sales.dto.request;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Size;

@Schema(name = "QuotationCancelRequest")
public record QuotationCancelRequest(@Size(max = 200) String reason) {
}
