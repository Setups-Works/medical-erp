package com.setupsworks.marunthagam.modules.compliance.dto.request;

import java.time.LocalDate;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.compliance.domain.PharmacistRules;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/** Limits follow the pharmacist table. {@code active} is read on change only. */
@Schema(name = "PharmacistRequest")
public record PharmacistRequest(
        @NotBlank(message = "Enter the pharmacist's name.")
        @Size(max = 100, message = "Keep the name under 100 characters.")
        @Pattern(regexp = PharmacistRules.TEXT_PATTERN, message = PharmacistRules.TEXT_MESSAGE) String name,
        @NotBlank(message = "Enter the registration number.")
        @Size(max = 40, message = "Keep the registration number under 40 characters.")
        @Pattern(regexp = PharmacistRules.TEXT_PATTERN, message = PharmacistRules.TEXT_MESSAGE) String regNo,
        @NotBlank(message = "Choose the state council.")
        @Size(max = 2) String councilState,
        @Size(max = 40, message = "Keep the qualification under 40 characters.")
        @Pattern(regexp = PharmacistRules.TEXT_PATTERN, message = PharmacistRules.TEXT_MESSAGE) String qualification,
        @Pattern(regexp = PharmacistRules.PHONE_PATTERN, message = PharmacistRules.PHONE_MESSAGE) String phone,
        UUID branchId,
        LocalDate validUntil,
        @Size(max = 200, message = "Keep the notes under 200 characters.")
        @Pattern(regexp = PharmacistRules.TEXT_PATTERN, message = PharmacistRules.TEXT_MESSAGE) String notes,
        Boolean active, UUID userId) {
}
