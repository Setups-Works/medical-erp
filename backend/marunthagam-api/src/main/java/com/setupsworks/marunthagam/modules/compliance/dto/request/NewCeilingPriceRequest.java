package com.setupsworks.marunthagam.modules.compliance.dto.request;

import java.time.LocalDate;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.compliance.domain.CeilingRules;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/** Limits follow compliance_ceiling_price (V202612091200). */
@Schema(name = "NewCeilingPriceRequest")
public record NewCeilingPriceRequest(
        @NotNull(message = "Choose the medicine.") UUID itemId,
        @NotBlank(message = "Enter the ceiling price.") String ceilingPrice,
        @NotNull(message = "Choose the date it starts.") LocalDate validFrom,
        @NotBlank(message = "Enter the notification number.")
        @Size(max = 100, message = "Keep the notification number under 100 characters.")
        @Pattern(regexp = CeilingRules.TEXT_PATTERN, message = CeilingRules.TEXT_MESSAGE) String notificationNo,
        @NotNull(message = "Choose the notification date.") LocalDate notificationDate,
        @Size(max = 300, message = "Keep the note under 300 characters.")
        @Pattern(regexp = CeilingRules.TEXT_PATTERN, message = CeilingRules.TEXT_MESSAGE) String note) {
}
