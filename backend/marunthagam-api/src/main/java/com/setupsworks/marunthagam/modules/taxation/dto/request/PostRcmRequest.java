package com.setupsworks.marunthagam.modules.taxation.dto.request;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PastOrPresent;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

@Schema(name = "RcmRequest")
public record PostRcmRequest(@NotNull UUID id, @NotNull UUID branchId, @NotNull @PastOrPresent LocalDate docDate,
        @NotBlank @Size(max = 200) String supplierName,
        @Pattern(regexp = "|[0-9]{2}[A-Z0-9]{13}") String supplierGstin,
        @NotBlank @Size(max = 200) String description,
        @NotBlank @Pattern(regexp = "[0-9]{4,8}") String hsnSac, boolean interState,
        @Schema(type = "string") @NotNull @DecimalMin("0.01") @Digits(integer = 12, fraction = 2) BigDecimal taxable,
        @Schema(type = "string") @NotNull @DecimalMin("0.001") @DecimalMax("100") BigDecimal gstRate) {
}
