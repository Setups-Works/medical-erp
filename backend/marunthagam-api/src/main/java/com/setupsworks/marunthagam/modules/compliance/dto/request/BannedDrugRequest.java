package com.setupsworks.marunthagam.modules.compliance.dto.request;

import java.time.LocalDate;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.compliance.domain.BannedDrugRules;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/** Limits follow the table (V202612091100). */
@Schema(name = "BannedDrugRequest")
public record BannedDrugRequest(
        @NotBlank(message = "Choose banned or recalled.")
        @Pattern(regexp = "(?i)BANNED|RECALLED", message = "Choose banned or recalled.") String kind,
        @NotBlank(message = "Enter what is banned or recalled.")
        @Size(max = BannedDrugRules.TITLE_MAX, message = "Keep the name under 200 characters.")
        @Pattern(regexp = BannedDrugRules.TEXT_PATTERN, message = BannedDrugRules.TEXT_MESSAGE) String title,
        UUID itemId,
        @Size(max = BannedDrugRules.BATCH_MAX, message = "Keep the batch number under 40 characters.")
        @Pattern(regexp = BannedDrugRules.TEXT_PATTERN, message = BannedDrugRules.TEXT_MESSAGE) String batchNo,
        @NotBlank(message = "Enter the gazette or notice number.")
        @Size(max = BannedDrugRules.REFERENCE_MAX, message = "Keep the notice number under 100 characters.")
        @Pattern(regexp = BannedDrugRules.TEXT_PATTERN, message = BannedDrugRules.TEXT_MESSAGE) String referenceNo,
        @NotNull(message = "Enter the notice date.") LocalDate notifiedOn,
        @Size(max = BannedDrugRules.SOURCE_MAX, message = "Keep the source under 300 characters.")
        @Pattern(regexp = BannedDrugRules.TEXT_PATTERN, message = BannedDrugRules.TEXT_MESSAGE) String sourceNote,
        @Size(max = BannedDrugRules.REASON_MAX, message = "Keep the reason under 300 characters.")
        @Pattern(regexp = BannedDrugRules.TEXT_PATTERN, message = BannedDrugRules.TEXT_MESSAGE) String reason) {
}
