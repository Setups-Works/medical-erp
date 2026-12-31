package com.setupsworks.marunthagam.modules.party.dto.request;

import java.util.List;

import com.setupsworks.marunthagam.modules.party.domain.PartyFieldRules;
import com.setupsworks.marunthagam.modules.party.domain.SupplierFieldRules;

import io.swagger.v3.oas.annotations.media.Schema;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/**
 * Add supplier / Add customer: one shape for both, because they differ only in the option list of {@code kind}
 * (vendor_type or customer_type). {@code registrationType}: a {@code party_registration_type} code. {@code creditLimit} is
 * decimal text (money is never a number in JSON).
 */
@Schema(name = "PartyCreateRequest")
public record PartyCreateRequest(
        @Pattern(regexp = PartyFieldRules.CODE_PATTERN, message = SupplierFieldRules.CODE_MESSAGE) String code,
        @NotBlank(message = "Name is required.") @Size(max = 200, message = "Name can be up to 200 characters.")
        @Pattern(regexp = PartyFieldRules.NAME_PATTERN, message = PartyFieldRules.NAME_MESSAGE) String name,
        @Size(max = 200, message = "Print name can be up to 200 characters.")
        @Pattern(regexp = PartyFieldRules.NAME_PATTERN, message = PartyFieldRules.NAME_MESSAGE) String printName,
        @NotBlank(message = "Choose the type.") @Pattern(regexp = PartyFieldRules.OPTION_PATTERN, message = PartyFieldRules.OPTION_MESSAGE) String kind,
        @NotBlank(message = "Choose the GST registration type.")
        @Pattern(regexp = PartyFieldRules.OPTION_PATTERN, message = PartyFieldRules.OPTION_MESSAGE) String registrationType,
        @Pattern(regexp = SupplierFieldRules.GSTIN_PATTERN, message = SupplierFieldRules.GSTIN_MESSAGE) String gstin,
        @Pattern(regexp = PartyFieldRules.OPTION_PATTERN, message = PartyFieldRules.OPTION_MESSAGE) String rateMode,
        @Min(value = 0, message = SupplierFieldRules.CREDIT_DAYS_MESSAGE)
        @Max(value = 9999, message = SupplierFieldRules.CREDIT_DAYS_MESSAGE) Integer creditDays,
        @Pattern(regexp = PartyFieldRules.MONEY_PATTERN, message = PartyFieldRules.MONEY_MESSAGE) String creditLimit,
        @NotEmpty(message = "Add at least one contact.") @Size(max = 20, message = "Up to 20 contacts.")
        List<@Valid @NotNull PartyContactRequest> contacts,
        @NotNull(message = "Add the billing address.") @Size(max = 20, message = "Up to 20 addresses.")
        List<@Valid @NotNull PartyAddressRequest> addresses,
        @Size(max = 30, message = "Up to 30 licences.") List<@Valid @NotNull PartyLicenceRequest> licences) {
}
