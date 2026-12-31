package com.setupsworks.marunthagam.modules.party.dto.request;

import com.setupsworks.marunthagam.modules.party.domain.PartyFieldRules;
import com.setupsworks.marunthagam.modules.party.domain.SupplierFieldRules;

import io.swagger.v3.oas.annotations.media.Schema;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/** One address. {@code type} is an option of {@code party_address_type}; {@code stateCode} a GST state code. */
@Schema(name = "PartyAddressInput")
public record PartyAddressRequest(
        @NotBlank(message = "Choose the address type.") @Pattern(regexp = PartyFieldRules.OPTION_PATTERN, message = PartyFieldRules.OPTION_MESSAGE) String type,
        @Size(max = 100, message = "Keep the name under 100 characters.")
        @Pattern(regexp = PartyFieldRules.NAME_PATTERN, message = PartyFieldRules.NAME_MESSAGE) String name,
        @NotBlank(message = "Enter the address.") @Size(max = 200, message = "Keep the address under 200 characters.")
        @Pattern(regexp = PartyFieldRules.NAME_PATTERN, message = PartyFieldRules.NAME_MESSAGE) String line1,
        @Size(max = 200, message = "Keep the address under 200 characters.")
        @Pattern(regexp = PartyFieldRules.NAME_PATTERN, message = PartyFieldRules.NAME_MESSAGE) String line2,
        @NotBlank(message = PartyFieldRules.PIN_MESSAGE) @Pattern(regexp = PartyFieldRules.PIN_PATTERN, message = PartyFieldRules.PIN_MESSAGE) String pincode,
        @NotBlank(message = "Choose the state.") @Pattern(regexp = SupplierFieldRules.STATE_PATTERN,
                message = SupplierFieldRules.STATE_MESSAGE) String stateCode,
        @Size(max = 100, message = "Keep the district under 100 characters.")
        @Pattern(regexp = PartyFieldRules.NAME_PATTERN, message = PartyFieldRules.NAME_MESSAGE) String district,
        @NotBlank(message = "Enter the city.") @Size(max = 100, message = "Keep the city under 100 characters.")
        @Pattern(regexp = PartyFieldRules.NAME_PATTERN, message = PartyFieldRules.NAME_MESSAGE) String city) {
}
