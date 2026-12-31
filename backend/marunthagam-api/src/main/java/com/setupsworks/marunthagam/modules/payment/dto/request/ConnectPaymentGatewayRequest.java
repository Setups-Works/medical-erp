package com.setupsworks.marunthagam.modules.payment.dto.request;

import io.swagger.v3.oas.annotations.media.Schema;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

@Schema(name = "PaymentGatewayRequest")
public record ConnectPaymentGatewayRequest(
        @NotBlank @Pattern(regexp = "rzp_(test|live)_[A-Za-z0-9]{6,40}") String keyId,
        @NotBlank @Size(max = 200) String keySecret, boolean enabled) {

    /** Never the secret. */
    @Override
    public String toString() {
        return "ConnectPaymentGatewayRequest[keyId=" + keyId + ", enabled=" + enabled + "]";
    }
}
