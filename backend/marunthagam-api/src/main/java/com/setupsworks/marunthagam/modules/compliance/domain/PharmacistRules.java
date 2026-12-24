package com.setupsworks.marunthagam.modules.compliance.domain;

import java.time.LocalDate;

/**
 * Field rules of the Pharmacist master (CMP-04), shared by the request (layer 2), the service (layer 3) and the tests;
 * the pharmacist table's constraints mirror them. Builder's choices for Prakalya to confirm: the name, registration
 * number and state council are required; the registration is unique with its council ignoring case and spaces; the
 * valid-until date is a record only and the expiry mark never blocks anything.
 */
public final class PharmacistRules {

    /** Anything but control characters. */
    public static final String TEXT_PATTERN = "[^\\p{Cntrl}]*";
    public static final String TEXT_MESSAGE = "Remove line breaks and other control characters.";
    /** Empty, or 10 digits starting 6 to 9 (VALIDATION_AND_BUSINESS_RULES.md section 4), as the doctor master. */
    public static final String PHONE_PATTERN = "^([6-9][0-9]{9})?$";
    public static final String PHONE_MESSAGE = "Enter a 10-digit mobile number starting with 6, 7, 8 or 9.";

    /** How a registration stands today: only a mark, never a block. */
    public enum Expiry { EXPIRED, EXPIRING }

    private PharmacistRules() {
    }

    /** Trimmed with runs of spaces collapsed; blank becomes null. */
    public static String tidy(String text) {
        if (text == null || text.isBlank()) {
            return null;
        }
        return text.strip().replaceAll("\\s+", " ");
    }

    /**
     * EXPIRED when the valid-until day has passed, EXPIRING when it falls within {@code warningDays} days from today
     * (the last day itself counts as valid), otherwise null (also when no date is recorded).
     */
    public static Expiry expiry(LocalDate validUntil, LocalDate today, int warningDays) {
        if (validUntil == null) {
            return null;
        }
        if (validUntil.isBefore(today)) {
            return Expiry.EXPIRED;
        }
        return validUntil.isAfter(today.plusDays(warningDays)) ? null : Expiry.EXPIRING;
    }
}
