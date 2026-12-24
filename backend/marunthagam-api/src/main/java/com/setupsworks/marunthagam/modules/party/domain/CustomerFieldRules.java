package com.setupsworks.marunthagam.modules.party.domain;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/**
 * The field rules of a customer or retailer, in one place for every way one gets created (today the Customer import; the Add
 * customer page, P6, will use the same). They mirror the {@code party} constraints (V202612012200) and the validation
 * catalogue; the messages are friendly sentences. Everything is text here (a file cell or a form box); the creating
 * code turns it into numbers. GSTIN, state and uniqueness checks need data and are made by the service, not here.
 */
public final class CustomerFieldRules {

    public static final String CODE_PATTERN = "^[A-Za-z0-9/_-]{1,30}$";
    public static final String CODE_MESSAGE = "Code can use letters, digits, / _ - only, up to 30 characters.";
    public static final String GSTIN_PATTERN = "^[0-9]{2}[A-Z]{5}[0-9]{4}[A-Z][1-9A-Z]Z[0-9A-Z]$";
    public static final String GSTIN_MESSAGE = "Enter a valid 15 character GSTIN.";
    public static final String PHONE_PATTERN = "^[6-9][0-9]{9}$";
    public static final String PHONE_MESSAGE = "Enter a 10 digit mobile number starting with 6 to 9.";
    public static final String STATE_PATTERN = "^[0-9]{2}$";
    public static final String STATE_MESSAGE = "State code is the 2 digit GST state code, for example 33.";
    public static final String CREDIT_DAYS_PATTERN = "^[0-9]{1,4}$";
    public static final String CREDIT_DAYS_MESSAGE = "Credit days is a whole number from 0 to 9999.";
    public static final String NAME_REQUIRED_MESSAGE = "Customer name is required.";
    public static final String NAME_PATTERN = "^[^\\p{Cntrl}]*$";
    public static final String NAME_MESSAGE = "Name can't contain control characters.";
    public static final String NAME_TAKEN_MESSAGE = "A customer with this name already exists.";
    public static final String GSTIN_TAKEN_MESSAGE = "A customer with this GSTIN already exists.";
    public static final String CODE_TAKEN_MESSAGE = "This code is already used. Pick another.";

    private CustomerFieldRules() {
    }

    /** One customer as text (the type is not here: the creating code reads it). Null = not given. */
    public record Fields(
            @Pattern(regexp = CODE_PATTERN, message = CODE_MESSAGE) String code,
            @NotBlank(message = NAME_REQUIRED_MESSAGE) @Size(max = 200, message = "Name can be up to 200 characters.")
            @Pattern(regexp = NAME_PATTERN, message = NAME_MESSAGE) String name,
            @Size(max = 200, message = "Print name can be up to 200 characters.")
            @Pattern(regexp = NAME_PATTERN, message = NAME_MESSAGE) String printName,
            @Pattern(regexp = GSTIN_PATTERN, message = GSTIN_MESSAGE) String gstin,
            @Pattern(regexp = STATE_PATTERN, message = STATE_MESSAGE) String stateCode,
            @Pattern(regexp = PHONE_PATTERN, message = PHONE_MESSAGE) String phone,
            @Pattern(regexp = CREDIT_DAYS_PATTERN, message = CREDIT_DAYS_MESSAGE) String creditDays) {
    }
}
