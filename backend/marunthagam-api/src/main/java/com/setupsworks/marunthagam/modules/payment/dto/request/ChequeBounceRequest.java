package com.setupsworks.marunthagam.modules.payment.dto.request;

import java.time.LocalDate;

import io.swagger.v3.oas.annotations.media.Schema;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

@Schema(name = "BounceRequest")
public record ChequeBounceRequest(
        @NotNull(message = "Choose the day the cheque came back.") LocalDate bouncedOn,
        @NotBlank(message = "Choose the reason the bank gave.") @Size(max = 30) String reasonCode,
        @Size(max = 200) @Pattern(regexp = SettlementText.NO_CONTROL) String note,
        @Pattern(regexp = "[0-9]{1,8}(\\.[0-9]{1,2})?", message = "Use an amount with up to 2 decimals, like 250.00.")
        String charge) {
}
