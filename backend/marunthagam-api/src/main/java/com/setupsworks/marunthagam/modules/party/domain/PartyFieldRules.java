package com.setupsworks.marunthagam.modules.party.domain;

/**
 * The field shapes of Add supplier and Add customer (PTY-01/02/03, PTY-16..19, PTY-24). They mirror the {@code party},
 * {@code party_contact}, {@code party_address} and {@code party_licence} constraints (V202612072000) and the validation
 * catalogue; the Zod schemas in {@code packages/validation} say the same in the same words. Rules that need data (option
 * lists, GSTIN state, uniqueness, one primary contact, one billing address) are made by {@code PartyAddService}.
 */
public final class PartyFieldRules {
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

    private PartyFieldRules() {
    }
}
