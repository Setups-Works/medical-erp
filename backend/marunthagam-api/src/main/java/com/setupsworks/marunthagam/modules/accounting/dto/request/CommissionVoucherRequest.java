package com.setupsworks.marunthagam.modules.accounting.dto.request;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/** The id is the client's, so a repeat returns the first voucher. A null side is SALES. */
@Schema(name = "CommissionVoucherRequest")
public record CommissionVoucherRequest(@NotNull UUID id,
        @NotBlank @Pattern(regexp = "SALESMAN|AGENT") String payeeType, UUID salesmanId,
        @Size(max = 100) String agentName, LocalDate date, @NotNull LocalDate from, @NotNull LocalDate to,
        @DecimalMin("0.01") @DecimalMax("9999999999") @Schema(type = "string") BigDecimal baseAmount,
        @DecimalMin("0.01") @DecimalMax("100") @Schema(type = "string") BigDecimal percent, UUID agentId,
        @Pattern(regexp = "SALES|PURCHASE") String side) {
}
