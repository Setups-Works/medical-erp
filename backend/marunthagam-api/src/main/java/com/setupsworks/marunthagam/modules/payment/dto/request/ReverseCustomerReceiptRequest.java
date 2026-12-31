package com.setupsworks.marunthagam.modules.payment.dto.request;

import io.swagger.v3.oas.annotations.media.Schema;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

@Schema(name = "ReverseCustomerReceiptRequest")
public record ReverseCustomerReceiptRequest(
        @NotBlank @Size(max = 200) @Pattern(regexp = SettlementText.NO_CONTROL) String reason) {
}
