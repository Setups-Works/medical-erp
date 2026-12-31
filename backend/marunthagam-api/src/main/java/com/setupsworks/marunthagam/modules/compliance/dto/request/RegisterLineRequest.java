package com.setupsworks.marunthagam.modules.compliance.dto.request;

import java.math.BigDecimal;
import java.time.LocalDate;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import org.springframework.format.annotation.DateTimeFormat;

@Schema(name = "RegisterLineRequest")
public record RegisterLineRequest(
        @NotBlank(message = "Enter the drug name.") @Size(max = 200, message = "The drug name must be 200 characters or fewer.") String drugName,
        @NotNull(message = "Enter the quantity.") @jakarta.validation.constraints.DecimalMin(value = "0", inclusive = false, message = "The quantity must be above 0.")
        @jakarta.validation.constraints.DecimalMax(value = "1000000", message = "The quantity is too large.")
        @jakarta.validation.constraints.Digits(integer = 7, fraction = 4, message = "The quantity can have at most 4 decimals.") BigDecimal quantity,
        @NotBlank(message = "Enter the manufacturer.") @Size(max = 200, message = "The manufacturer must be 200 characters or fewer.") String manufacturer,
        @NotBlank(message = "Enter the batch number.") @Size(max = 60, message = "The batch number must be 60 characters or fewer.") String batchNo,
        @NotNull(message = "Enter the expiry date.") @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate expiryDate) {
}
