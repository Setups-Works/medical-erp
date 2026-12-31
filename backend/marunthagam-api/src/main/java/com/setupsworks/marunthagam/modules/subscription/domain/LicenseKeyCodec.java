package com.setupsworks.marunthagam.modules.subscription.domain;

import java.security.SecureRandom;

/**
 * The license key format, in ONE place (docs/architecture/LICENSING.md section 3). The same algorithm is mirrored in
 * {@code packages/validation/src/licenseKey.ts}; both must pass every case in
 * {@code contracts/licensing/license-key-vectors.json}. Change the vectors first, then both implementations.
 *
 * <p>A key is {@code MENO-} and 20 characters of Crockford Base32 ({@code 0-9 A-Z} without {@code I L O U}) in four
 * groups of five. The last character is a Luhn mod-32 check character over the 19 characters before it (the
 * {@code MENO} prefix is not part of the sum). Reading rules for what a person types: letters in any case; spaces,
 * tabs, line breaks, no-break spaces and hyphens are ignored; {@code I} and {@code L} are read as {@code 1}, {@code O}
 * as {@code 0}. The canonical form (what is hashed) is {@code MENO} plus the 20 characters, upper case, no separators. Only ASCII letters are folded to upper case.
 * Never log a key or put it in an error: show {@link #last4} only.
 */
public final class LicenseKeyCodec {

    public static final String PREFIX = "MENO";
    public static final String ALPHABET = "0123456789ABCDEFGHJKMNPQRSTVWXYZ";
    public static final int PAYLOAD_LENGTH = 20;
    /** Longer input is refused before any work is done (a key is 27 characters with its hyphens). */
    private static final int MAX_INPUT = 100;
    private static final int BASE = ALPHABET.length();

    public enum Problem {
        NONE, FORMAT, CHECK
    }

    /** {@code canonical} is null unless {@code problem} is NONE. */
    public record Parsed(Problem problem, String canonical) {
        public boolean ok() {
            return problem == Problem.NONE;
        }
    }

    private LicenseKeyCodec() {
    }

    /** Reads what a person typed or pasted. FORMAT = wrong shape or characters, CHECK = shape fine, check character wrong. */
    public static Parsed parse(String raw) {
        if (raw == null || raw.length() > MAX_INPUT) {
            return new Parsed(Problem.FORMAT, null);
        }
        StringBuilder cleaned = new StringBuilder(raw.length());
        for (int i = 0; i < raw.length(); i++) {
            char c = raw.charAt(i);
            if (c == ' ' || c == '\t' || c == '\r' || c == '\n' || c == ' ' || c == '-') {
                continue;
            }
            cleaned.append(read(c));
        }
        String s = cleaned.toString();
        // The prefix is read with the same I/L/O rules, so MEN0 is MENO.
        if (s.length() != PREFIX.length() + PAYLOAD_LENGTH || !s.startsWith("MEN0")) {
            return new Parsed(Problem.FORMAT, null);
        }
        String payload = s.substring(PREFIX.length());
        for (int i = 0; i < payload.length(); i++) {
            if (ALPHABET.indexOf(payload.charAt(i)) < 0) {
                return new Parsed(Problem.FORMAT, null);
            }
        }
        if (checkChar(payload.substring(0, PAYLOAD_LENGTH - 1)) != payload.charAt(PAYLOAD_LENGTH - 1)) {
            return new Parsed(Problem.CHECK, null);
        }
        return new Parsed(Problem.NONE, PREFIX + payload);
    }

    /** {@code MENO-XXXXX-XXXXX-XXXXX-XXXXX} from a canonical key. */
    public static String format(String canonical) {
        String p = canonical.substring(PREFIX.length());
        return PREFIX + "-" + p.substring(0, 5) + "-" + p.substring(5, 10) + "-" + p.substring(10, 15) + "-"
                + p.substring(15);
    }

    /** The only part of a key that may be shown or stored in clear. */
    public static String last4(String canonical) {
        return canonical.substring(canonical.length() - 4);
    }

    /** A new random canonical key (95 random bits). For the issuing page (LIC-02) and tests. */
    public static String generate(SecureRandom random) {
        StringBuilder payload = new StringBuilder();
        for (int i = 0; i < PAYLOAD_LENGTH - 1; i++) {
            payload.append(ALPHABET.charAt(random.nextInt(BASE)));
        }
        payload.append(checkChar(payload.toString()));
        return PREFIX + payload;
    }

    /** Luhn mod-32: double every second character from the right, add the digits of each product in base 32. */
    static char checkChar(String data) {
        int factor = 2;
        int sum = 0;
        for (int i = data.length() - 1; i >= 0; i--) {
            int addend = factor * ALPHABET.indexOf(data.charAt(i));
            factor = factor == 2 ? 1 : 2;
            sum += addend / BASE + addend % BASE;
        }
        return ALPHABET.charAt((BASE - sum % BASE) % BASE);
    }

    /** Only ASCII letters are upper-cased, so Java and JavaScript read every other character the same way. */
    private static char read(char c) {
        char u = c >= 'a' && c <= 'z' ? (char) (c - 32) : c;
        return switch (u) {
            case 'I', 'L' -> '1';
            case 'O' -> '0';
            default -> u;
        };
    }
}
