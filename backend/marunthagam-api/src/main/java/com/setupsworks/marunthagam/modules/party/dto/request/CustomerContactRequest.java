package com.setupsworks.marunthagam.modules.party.dto.request;

import com.setupsworks.marunthagam.modules.party.domain.PartyFieldRules;

import io.swagger.v3.oas.annotations.media.Schema;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/** {@code address} left out keeps the billing address. */
@Schema(name = "CustomerContactRequest")
public record CustomerContactRequest(
        @NotBlank(message = "Name is required.") @Size(max = 200, message = "Name can be up to 200 characters.")
        @Pattern(regexp = PartyFieldRules.NAME_PATTERN, message = PartyFieldRules.NAME_MESSAGE) String name,
        @NotBlank(message = PartyFieldRules.MOBILE_MESSAGE)
        @Pattern(regexp = PartyFieldRules.MOBILE_PATTERN, message = PartyFieldRules.MOBILE_MESSAGE) String mobile,
        @Valid PartyAddressRequest address) {
}
