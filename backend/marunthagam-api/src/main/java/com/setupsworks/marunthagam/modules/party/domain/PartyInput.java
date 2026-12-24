package com.setupsworks.marunthagam.modules.party.domain;

import java.time.LocalDate;
import java.util.List;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/**
 * The body of Add supplier and Add customer (PTY-01/02/03, PTY-16..19, PTY-24): one shape for both, because the two
 * pages differ only in the option list of {@code kind}. The field shapes mirror the {@code party}, {@code party_contact},
 * {@code party_address} and {@code party_licence} constraints (V202612072000) and the validation catalogue; the Zod
 * schemas in {@code packages/validation} say the same in the same words. Rules that need data (option lists, GSTIN
 * state, uniqueness, one primary contact, one billing address) are made by {@code PartyAddService}.
 */
public final class PartyInput {

    public static final String CODE_PATTERN = SupplierFieldRules.CODE_PATTERN;
    public static final String NAME_PATTERN = SupplierFieldRules.NAME_PATTERN;
    public static final String NAME_MESSAGE = SupplierFieldRules.NAME_MESSAGE;
    public static final String OPTION_PATTERN = "^[A-Z0-9_]{1,50}$";
    public static final String OPTION_MESSAGE = "Choose one of the listed options.";
    public static final String MOBILE_PATTERN = SupplierFieldRules.PHONE_PATTERN;
    public static final String MOBILE_MESSAGE = "Enter a 10-digit mobile number starting with 6, 7, 8 or 9.";
    public static final String EMAIL_PATTERN = "^[^@\\s]+@[^@\\s]+\\.[^@\\s]+$";
    public static final String EMAIL_MESSAGE = "Enter a valid email address.";
    public static final String OFFICE_PATTERN = "^[0-9 ()+-]{6,20}$";
    public static final String OFFICE_MESSAGE = "Office number can use digits, spaces, + ( ) - only, 6 to 20 characters.";
    public static final String PIN_PATTERN = "^[1-9][0-9]{5}$";
    public static final String PIN_MESSAGE = "Enter a 6-digit PIN code.";
    public static final String MONEY_PATTERN = "^[0-9]{1,13}(\\.[0-9]{1,2})?$";
    public static final String MONEY_MESSAGE = "Enter an amount like 2500 or 2500.50.";

    private PartyInput() {
    }

    /** One contact person. {@code type} is an option of {@code party_contact_type}. */
    @io.swagger.v3.oas.annotations.media.Schema(name = "PartyContactInput")
    public record Contact(
            @NotBlank(message = "Choose the contact type.") @Pattern(regexp = OPTION_PATTERN, message = OPTION_MESSAGE) String type,
            @NotBlank(message = "Enter the contact person's name.") @Size(max = 100, message = "Keep the name under 100 characters.")
            @Pattern(regexp = NAME_PATTERN, message = NAME_MESSAGE) String person,
            @Size(max = 100, message = "Keep the designation under 100 characters.")
            @Pattern(regexp = NAME_PATTERN, message = NAME_MESSAGE) String designation,
            @Size(max = 254, message = "Keep the email under 254 characters.")
            @Pattern(regexp = EMAIL_PATTERN, message = EMAIL_MESSAGE) String email,
            @Pattern(regexp = MOBILE_PATTERN, message = MOBILE_MESSAGE) String mobile,
            @Pattern(regexp = OFFICE_PATTERN, message = OFFICE_MESSAGE) String officeNo) {
    }

    /** One address. {@code type} is an option of {@code party_address_type}; {@code stateCode} a GST state code. */
    @io.swagger.v3.oas.annotations.media.Schema(name = "PartyAddressInput")
    public record Address(
            @NotBlank(message = "Choose the address type.") @Pattern(regexp = OPTION_PATTERN, message = OPTION_MESSAGE) String type,
            @Size(max = 100, message = "Keep the name under 100 characters.")
            @Pattern(regexp = NAME_PATTERN, message = NAME_MESSAGE) String name,
            @NotBlank(message = "Enter the address.") @Size(max = 200, message = "Keep the address under 200 characters.")
            @Pattern(regexp = NAME_PATTERN, message = NAME_MESSAGE) String line1,
            @Size(max = 200, message = "Keep the address under 200 characters.")
            @Pattern(regexp = NAME_PATTERN, message = NAME_MESSAGE) String line2,
            @NotBlank(message = PIN_MESSAGE) @Pattern(regexp = PIN_PATTERN, message = PIN_MESSAGE) String pincode,
            @NotBlank(message = "Choose the state.") @Pattern(regexp = SupplierFieldRules.STATE_PATTERN,
                    message = SupplierFieldRules.STATE_MESSAGE) String stateCode,
            @Size(max = 100, message = "Keep the district under 100 characters.")
            @Pattern(regexp = NAME_PATTERN, message = NAME_MESSAGE) String district,
            @NotBlank(message = "Enter the city.") @Size(max = 100, message = "Keep the city under 100 characters.")
            @Pattern(regexp = NAME_PATTERN, message = NAME_MESSAGE) String city) {
    }

    /** One licence row. {@code kind} is an option of {@code party_licence_kind}; {@code form} only for a drug licence. */
    @io.swagger.v3.oas.annotations.media.Schema(name = "PartyLicenceInput")
    public record Licence(
            @NotBlank(message = "Choose the licence kind.") @Pattern(regexp = OPTION_PATTERN, message = OPTION_MESSAGE) String kind,
            @Pattern(regexp = OPTION_PATTERN, message = OPTION_MESSAGE) String form,
            @NotBlank(message = "Enter the licence number.") @Size(min = 3, max = 40,
                    message = "Licence numbers have 3 to 40 characters.")
            @Pattern(regexp = NAME_PATTERN, message = NAME_MESSAGE) String number,
            LocalDate validFrom,
            @NotNull(message = "Enter the date the licence is valid to.") LocalDate validTo) {
    }

    /**
     * Add supplier / Add customer. {@code kind}: supplier_type or customer_type option. {@code registrationType}: a
     * {@code party_registration_type} code. {@code creditLimit} is decimal text (money is never a number in JSON).
     */
    @io.swagger.v3.oas.annotations.media.Schema(name = "PartyCreateRequest")
    public record Create(
            @Pattern(regexp = CODE_PATTERN, message = SupplierFieldRules.CODE_MESSAGE) String code,
            @NotBlank(message = "Name is required.") @Size(max = 200, message = "Name can be up to 200 characters.")
            @Pattern(regexp = NAME_PATTERN, message = NAME_MESSAGE) String name,
            @Size(max = 200, message = "Print name can be up to 200 characters.")
            @Pattern(regexp = NAME_PATTERN, message = NAME_MESSAGE) String printName,
            @NotBlank(message = "Choose the type.") @Pattern(regexp = OPTION_PATTERN, message = OPTION_MESSAGE) String kind,
            @NotBlank(message = "Choose the GST registration type.")
            @Pattern(regexp = OPTION_PATTERN, message = OPTION_MESSAGE) String registrationType,
            @Pattern(regexp = SupplierFieldRules.GSTIN_PATTERN, message = SupplierFieldRules.GSTIN_MESSAGE) String gstin,
            @Pattern(regexp = OPTION_PATTERN, message = OPTION_MESSAGE) String rateMode,
            @Min(value = 0, message = SupplierFieldRules.CREDIT_DAYS_MESSAGE)
            @Max(value = 9999, message = SupplierFieldRules.CREDIT_DAYS_MESSAGE) Integer creditDays,
            @Pattern(regexp = MONEY_PATTERN, message = MONEY_MESSAGE) String creditLimit,
            @NotEmpty(message = "Add at least one contact.") @Size(max = 20, message = "Up to 20 contacts.")
            List<@Valid @NotNull Contact> contacts,
            @NotNull(message = "Add the billing address.") @Size(max = 20, message = "Up to 20 addresses.")
            List<@Valid @NotNull Address> addresses,
            @Size(max = 30, message = "Up to 30 licences.") List<@Valid @NotNull Licence> licences) {
    }
}
