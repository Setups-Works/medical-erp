package com.setupsworks.marunthagam.modules.party.dto.request;

import java.time.LocalDate;

import com.setupsworks.marunthagam.modules.party.domain.PartyFieldRules;

import io.swagger.v3.oas.annotations.media.Schema;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/** One licence. {@code kind} is an option of {@code party_licence_kind}; {@code form} only for a drug licence. */
@Schema(name = "PartyLicenceInput")
public record PartyLicenceRequest(
        @NotBlank(message = "Choose the licence kind.") @Pattern(regexp = PartyFieldRules.OPTION_PATTERN, message = PartyFieldRules.OPTION_MESSAGE) String kind,
        @Pattern(regexp = PartyFieldRules.OPTION_PATTERN, message = PartyFieldRules.OPTION_MESSAGE) String form,
        @NotBlank(message = "Enter the licence number.") @Size(min = 3, max = 40,
                message = "Licence numbers have 3 to 40 characters.")
        @Pattern(regexp = PartyFieldRules.NAME_PATTERN, message = PartyFieldRules.NAME_MESSAGE) String number,
        LocalDate validFrom,
        @NotNull(message = "Enter the date the licence is valid to.") LocalDate validTo) {
}
