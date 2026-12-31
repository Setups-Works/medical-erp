package com.setupsworks.marunthagam.modules.compliance.dto.request;

import java.util.UUID;

import com.setupsworks.marunthagam.modules.compliance.domain.BannedDrugRules;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

@Schema(name = "BannedDrugMatchDismissRequest")
public record BannedDrugMatchDismissRequest(@NotNull UUID noticeId, @NotNull UUID itemId,
        @NotBlank(message = "Write why it is not the same medicine.")
        @Size(min = BannedDrugRules.LIFT_NOTE_MIN, max = BannedDrugRules.LIFT_NOTE_MAX,
                message = "Write a note of 3 to 200 characters.")
        @Pattern(regexp = BannedDrugRules.TEXT_PATTERN, message = BannedDrugRules.TEXT_MESSAGE) String note) {
}
