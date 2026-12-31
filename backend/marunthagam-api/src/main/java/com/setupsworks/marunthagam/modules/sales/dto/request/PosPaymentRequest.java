package com.setupsworks.marunthagam.modules.sales.dto.request;

import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

@Schema(name = "PosPaymentRequest")
public record PosPaymentRequest(@NotNull @Size(max = 10) String tender, @NotNull @Size(max = 14) String amount,
        @Size(max = 40) String reference, UUID terminalId) {
}
