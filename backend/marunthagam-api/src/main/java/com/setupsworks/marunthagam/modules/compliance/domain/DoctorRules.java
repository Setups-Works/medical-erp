package com.setupsworks.marunthagam.modules.compliance.domain;

import com.setupsworks.marunthagam.common.error.ErrorKind;
import com.setupsworks.marunthagam.common.error.MarunthagamException;

/**
 * Field rules of the Doctor master (PTY-05, PTY-32), shared by the request (layer 2), the service (layer 3) and the
 * tests; the doctor table's constraints mirror them. Builder's choices for Prakalya to confirm: only the name is
 * required; registration no. and state council come together or not at all; an address, once started, needs line 1,
 * PIN, state and city; the phone is a 10-digit mobile.
 */
public final class DoctorRules {

    /** Anything but control characters. */
    public static final String TEXT_PATTERN = "[^\\p{Cntrl}]*";
    public static final String TEXT_MESSAGE = "Remove line breaks and other control characters.";
    /** Empty, or 10 digits starting 6 to 9 (VALIDATION_AND_BUSINESS_RULES.md section 4). */
    public static final String PHONE_PATTERN = "^([6-9][0-9]{9})?$";
    public static final String PHONE_MESSAGE = "Enter a 10-digit mobile number starting with 6, 7, 8 or 9.";
    public static final String PIN_PATTERN = "^([1-9][0-9]{5})?$";
    public static final String PIN_MESSAGE = "Enter a 6-digit PIN code.";

    private DoctorRules() {
    }

    /** Trimmed with runs of spaces collapsed; blank becomes null. */
    public static String tidy(String text) {
        if (text == null || text.isBlank()) {
            return null;
        }
        return text.strip().replaceAll("\\s+", " ");
    }

    /** Both or neither of the registration number and its state council. 422 with the missing field. */
    public static void registration(String regNo, String councilState) {
        if (regNo != null && councilState == null) {
            throw incomplete("COMPLIANCE_DOCTOR_REGISTRATION_INCOMPLETE", "councilState",
                    "Choose the state council that issued this registration number.");
        }
        if (regNo == null && councilState != null) {
            throw incomplete("COMPLIANCE_DOCTOR_REGISTRATION_INCOMPLETE", "regNo",
                    "Enter the registration number, or clear the state council.");
        }
    }

    /** Nothing, or at least line 1, PIN, state and city. 422 with the first missing field. */
    public static void address(String line1, String line2, String pincode, String stateCode, String district,
            String city) {
        if (line1 == null && line2 == null && pincode == null && stateCode == null && district == null
                && city == null) {
            return;
        }
        require(line1, "line1", "Enter the first line of the address.");
        require(pincode, "pincode", PIN_MESSAGE);
        require(stateCode, "stateCode", "Choose the state.");
        require(city, "city", "Enter the city.");
    }

    private static void require(String value, String field, String message) {
        if (value == null) {
            throw incomplete("COMPLIANCE_DOCTOR_ADDRESS_INCOMPLETE", field, message);
        }
    }

    private static MarunthagamException incomplete(String code, String field, String message) {
        return new MarunthagamException(ErrorKind.RULE_VIOLATION, code, message).setProperty("field", field);
    }
}
