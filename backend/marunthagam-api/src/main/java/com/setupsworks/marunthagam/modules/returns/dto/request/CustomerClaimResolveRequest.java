package com.setupsworks.marunthagam.modules.returns.dto.request;

import java.time.LocalDate;

import com.setupsworks.marunthagam.modules.returns.domain.SupplierClaimRules;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

@Schema(name = "CustomerClaimResolveRequest")
public record CustomerClaimResolveRequest(
        @NotNull @Size(min = 1, max = SupplierClaimRules.CREDIT_NOTE_NO_MAX) String creditNoteNo,
        @NotNull @Schema(description = "Not after today, not before the claim date") LocalDate creditNoteDate,
        @NotNull @Pattern(regexp = SupplierClaimRules.AMOUNT_PATTERN, message = SupplierClaimRules.AMOUNT_MESSAGE)
        @Schema(description = "Above 0, decimal text; may differ from the amount claimed") String creditAmount) {
}
