package com.setupsworks.marunthagam.modules.catalog.dto.request;

import java.math.BigDecimal;

import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/**
 * The whole set of values, to add or to change; no {@code active} means active. Limits follow storage_condition
 * (V202612011400): name 1–100, temperatures -100…100 with one decimal.
 */
public record StorageConditionRequest(
        @NotBlank @Size(max = 100) @Pattern(regexp = "[^\\p{Cntrl}]*") String name,
        @DecimalMin("-100") @DecimalMax("100") @Digits(integer = 3, fraction = 1) BigDecimal minTempC,
        @DecimalMin("-100") @DecimalMax("100") @Digits(integer = 3, fraction = 1) BigDecimal maxTempC,
        @NotNull Boolean coldChain,
        Boolean active) {
}
