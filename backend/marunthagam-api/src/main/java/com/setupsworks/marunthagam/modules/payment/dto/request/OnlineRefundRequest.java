package com.setupsworks.marunthagam.modules.payment.dto.request;

import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

@Schema(name = "OnlineRefundRequest")
public record OnlineRefundRequest(
        @NotNull @Pattern(regexp = "\\d{1,9}(\\.\\d{1,2})?", message = "Enter an amount with up to 2 decimals.") String amount,
        @Schema(description = "The posted credit note this pays out; needed for money that is on a bill") UUID creditNoteId,
        @NotBlank(message = "Say why the money goes back.") @Size(max = 200) @Pattern(regexp = "[^\\p{Cntrl}]*") String reason) {
}
