package com.setupsworks.marunthagam.modules.catalog.domain;

import java.util.regex.Pattern;

/**
 * Barcode shape rules (CAT-04), pure so the service, the tests and the database function {@code gs1_check_ok} (V202612071540)
 * say the same thing. Builder's rules, Prakalya to confirm: a code made only of digits and 8, 12, 13 or 14 long is an
 * EAN-8, UPC-A, EAN-13 or GTIN-14 and its GS1 check digit must be right; a 13-digit code starting with 2 is the pharmacy's
 * own (INTERNAL: GS1 keeps the 20 to 29 prefixes for in-store use); any other code of 3 to 48 letters, digits or . _ / -
 * is a supplier's own (OTHER).
 */
public final class BarcodeRules {

    public static final String EAN13 = "EAN13";
    public static final String EAN8 = "EAN8";
    public static final String UPCA = "UPCA";
    public static final String GTIN14 = "GTIN14";
    public static final String INTERNAL = "INTERNAL";
    public static final String OTHER = "OTHER";

    /** Shape for Bean Validation; the same pattern is in the Zod schema and the table CHECK. */
    public static final String CODE = "\\s*[A-Za-z0-9._/-]{3,48}\\s*";
    public static final String CODE_MESSAGE = "Use 3 to 48 letters, digits, . _ / or - only.";
    public static final String CHECK_DIGIT_MESSAGE = "The check digit of this barcode is wrong. Scan it again or check the digits.";
    public static final String REQUIRED_MESSAGE = "Scan or type the barcode.";

    private static final Pattern DIGITS = Pattern.compile("[0-9]+");
    private static final Pattern OTHER_SHAPE = Pattern.compile("[A-Za-z0-9._/-]{3,48}");

    private BarcodeRules() {
    }

    /** A checked code and what it is. */
    public record Parsed(String code, String kind) {
    }

    /** Raised with the message to show when a code is not acceptable. */
    public static final class Invalid extends RuntimeException {
        private static final long serialVersionUID = 1L;

        Invalid(String message) {
            super(message);
        }
    }

    /** @throws Invalid when the code is blank, has a bad shape or a wrong GS1 check digit */
    public static Parsed parse(String raw) {
        String code = raw == null ? "" : raw.trim();
        if (code.isEmpty()) {
            throw new Invalid(REQUIRED_MESSAGE);
        }
        if (!OTHER_SHAPE.matcher(code).matches()) {
            throw new Invalid(CODE_MESSAGE);
        }
        boolean digits = DIGITS.matcher(code).matches();
        String kind = !digits ? OTHER : switch (code.length()) {
            case 8 -> EAN8;
            case 12 -> UPCA;
            case 13 -> code.charAt(0) == '2' ? INTERNAL : EAN13;
            case 14 -> GTIN14;
            default -> OTHER;
        };
        if (!OTHER.equals(kind) && !checkDigitOk(code)) {
            throw new Invalid(CHECK_DIGIT_MESSAGE);
        }
        return new Parsed(code, kind);
    }

    /** True when the last digit is the GS1 check digit of the ones before it. */
    public static boolean checkDigitOk(String digits) {
        if (!DIGITS.matcher(digits).matches() || digits.length() < 2) {
            return false;
        }
        return checkDigit(digits.substring(0, digits.length() - 1)) == digits.charAt(digits.length() - 1) - '0';
    }

    /** GS1 check digit of a payload: digits weighted 3, 1, 3, 1 … from the right. */
    public static int checkDigit(String payload) {
        int sum = 0;
        for (int i = 0; i < payload.length(); i++) {
            int digit = payload.charAt(payload.length() - 1 - i) - '0';
            sum += digit * (i % 2 == 0 ? 3 : 1);
        }
        return (10 - sum % 10) % 10;
    }

    /** The pharmacy's own EAN-13: 2, the number as 11 digits, the check digit. */
    public static String internalCode(long number) {
        if (number < 1 || number > 99_999_999_999L) {
            throw new IllegalArgumentException("number out of range");
        }
        String payload = "2" + String.format("%011d", number);
        return payload + checkDigit(payload);
    }
}
