package com.setupsworks.marunthagam.modules.returns.dto.request;

import java.time.LocalDate;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.returns.domain.SupplierClaimRules;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

@Schema(name = "SupplierClaimLineRequest")
public record SupplierClaimLineRequest(
        @NotNull UUID itemId,
        @NotNull @Size(min = 1, max = SupplierClaimRules.BATCH_NO_MAX) String batchNo,
        @NotNull @Schema(description = "Any date; an expiry claim is usually for a date already past") LocalDate expiryDate,
        @NotNull @Pattern(regexp = SupplierClaimRules.QTY_PATTERN, message = SupplierClaimRules.QTY_MESSAGE)
        @Schema(description = "Above 0, decimal text, e.g. \"10\" or \"2.5\"") String qty,
        @NotNull @Pattern(regexp = SupplierClaimRules.RATE_PATTERN, message = SupplierClaimRules.RATE_MESSAGE)
        @Schema(description = "Rate claimed per unit, above 0, decimal text, e.g. \"98.5\"") String rate,
        @Size(max = SupplierClaimRules.LINE_NOTES_MAX) String notes) {
}
