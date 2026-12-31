package com.setupsworks.marunthagam.modules.sales.dto.request;

import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Size;

@Schema(name = "QuotationPaymentRequest")
public record QuotationPaymentRequest(@Size(max = 20) String tender, @Size(max = 20) String amount, @Size(max = 100) String reference, UUID terminalId) {
}
