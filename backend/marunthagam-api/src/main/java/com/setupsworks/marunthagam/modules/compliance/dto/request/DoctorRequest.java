package com.setupsworks.marunthagam.modules.compliance.dto.request;

import com.setupsworks.marunthagam.modules.compliance.domain.DoctorRules;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/** Limits follow the doctor table (V202612081200). {@code active} is read on change only. */
@Schema(name = "DoctorRequest")
public record DoctorRequest(
        @NotBlank(message = "Enter the doctor's name.")
        @Size(max = 200, message = "Keep the name under 200 characters.")
        @Pattern(regexp = DoctorRules.TEXT_PATTERN, message = DoctorRules.TEXT_MESSAGE) String name,
        @Size(max = 100, message = "Keep the qualification under 100 characters.")
        @Pattern(regexp = DoctorRules.TEXT_PATTERN, message = DoctorRules.TEXT_MESSAGE) String qualification,
        @Size(max = 40, message = "Keep the registration number under 40 characters.")
        @Pattern(regexp = DoctorRules.TEXT_PATTERN, message = DoctorRules.TEXT_MESSAGE) String regNo,
        @Size(max = 2) String councilState,
        @Size(max = 100, message = "Keep the specialisation under 100 characters.")
        @Pattern(regexp = DoctorRules.TEXT_PATTERN, message = DoctorRules.TEXT_MESSAGE) String specialisation,
        @Size(max = 200, message = "Keep the clinic name under 200 characters.")
        @Pattern(regexp = DoctorRules.TEXT_PATTERN, message = DoctorRules.TEXT_MESSAGE) String clinic,
        @Pattern(regexp = DoctorRules.PHONE_PATTERN, message = DoctorRules.PHONE_MESSAGE) String phone,
        @Size(max = 200, message = "Keep the address line under 200 characters.")
        @Pattern(regexp = DoctorRules.TEXT_PATTERN, message = DoctorRules.TEXT_MESSAGE) String line1,
        @Size(max = 200, message = "Keep the address line under 200 characters.")
        @Pattern(regexp = DoctorRules.TEXT_PATTERN, message = DoctorRules.TEXT_MESSAGE) String line2,
        @Pattern(regexp = DoctorRules.PIN_PATTERN, message = DoctorRules.PIN_MESSAGE) String pincode,
        @Size(max = 2) String stateCode,
        @Size(max = 100, message = "Keep the district under 100 characters.")
        @Pattern(regexp = DoctorRules.TEXT_PATTERN, message = DoctorRules.TEXT_MESSAGE) String district,
        @Size(max = 100, message = "Keep the city under 100 characters.")
        @Pattern(regexp = DoctorRules.TEXT_PATTERN, message = DoctorRules.TEXT_MESSAGE) String city,
        Boolean active) {
}
