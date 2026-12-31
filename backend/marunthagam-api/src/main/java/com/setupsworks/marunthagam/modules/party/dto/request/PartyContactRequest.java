package com.setupsworks.marunthagam.modules.party.dto.request;

import com.setupsworks.marunthagam.modules.party.domain.PartyFieldRules;

import io.swagger.v3.oas.annotations.media.Schema;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/** One contact person. {@code type} is an option of {@code party_contact_type}. */
@Schema(name = "PartyContactInput")
public record PartyContactRequest(
        @NotBlank(message = "Choose the contact type.") @Pattern(regexp = PartyFieldRules.OPTION_PATTERN, message = PartyFieldRules.OPTION_MESSAGE) String type,
        @NotBlank(message = "Enter the contact person's name.") @Size(max = 100, message = "Keep the name under 100 characters.")
        @Pattern(regexp = PartyFieldRules.NAME_PATTERN, message = PartyFieldRules.NAME_MESSAGE) String person,
        @Size(max = 100, message = "Keep the designation under 100 characters.")
        @Pattern(regexp = PartyFieldRules.NAME_PATTERN, message = PartyFieldRules.NAME_MESSAGE) String designation,
        @Size(max = 254, message = "Keep the email under 254 characters.")
        @Pattern(regexp = PartyFieldRules.EMAIL_PATTERN, message = PartyFieldRules.EMAIL_MESSAGE) String email,
        @Pattern(regexp = PartyFieldRules.MOBILE_PATTERN, message = PartyFieldRules.MOBILE_MESSAGE) String mobile,
        @Pattern(regexp = PartyFieldRules.OFFICE_PATTERN, message = PartyFieldRules.OFFICE_MESSAGE) String officeNo) {
}
