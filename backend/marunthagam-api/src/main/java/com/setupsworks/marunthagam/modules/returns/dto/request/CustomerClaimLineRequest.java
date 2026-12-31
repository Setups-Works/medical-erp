package com.setupsworks.marunthagam.modules.returns.dto.request;

import java.time.LocalDate;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.returns.domain.CustomerClaimRules;
import com.setupsworks.marunthagam.modules.returns.domain.SupplierClaimRules;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

@Schema(name = "CustomerClaimLineRequest")
public record CustomerClaimLineRequest(
        @NotNull UUID itemId,
        @Size(max = CustomerClaimRules.BATCH_NO_MAX) @Schema(description = "Optional: a short supply or a rate difference may not be about one batch") String batchNo,
        @Schema(description = "The batch's expiry date; required on an expiry return") java.time.LocalDate expiryDate,
        @NotNull @Pattern(regexp = SupplierClaimRules.QTY_PATTERN, message = SupplierClaimRules.QTY_MESSAGE)
        @Schema(description = "Above 0, decimal text, e.g. \"10\" or \"2.5\"") String qty,
        @NotNull @Pattern(regexp = SupplierClaimRules.RATE_PATTERN, message = SupplierClaimRules.RATE_MESSAGE)
        @Schema(description = "Amount to credit per unit, above 0, decimal text, e.g. \"98.5\"") String rate,
        @Size(max = SupplierClaimRules.LINE_NOTES_MAX) String notes) {
}
