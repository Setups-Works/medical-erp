package com.setupsworks.marunthagam.modules.trade.domain;

import java.security.SecureRandom;
import java.util.Locale;

/** One-time invite codes: 12 letters and digits a person can read out, without 0/O and 1/I/L (about 59 bits). */
public final class InviteCodes {

    private static final String LETTERS = "ABCDEFGHJKMNPQRSTUVWXYZ23456789";
    private static final int LENGTH = 12;
    private static final int GROUP = 4;
    private static final SecureRandom RANDOM = new SecureRandom();

    private InviteCodes() {
    }

    /** e.g. {@code K7QM-2XRA-9TBD}. */
    public static String next() {
        StringBuilder s = new StringBuilder();
        for (int i = 0; i < LENGTH; i++) {
            if (i > 0 && i % GROUP == 0) {
                s.append('-');
            }
            s.append(LETTERS.charAt(RANDOM.nextInt(LETTERS.length())));
        }
        return s.toString();
    }

    /** What is hashed: capitals only, without the dashes and spaces a person may type. */
    public static String normalise(String typed) {
        return typed == null ? "" : typed.toUpperCase(Locale.ROOT).replaceAll("[^A-Z0-9]", "");
    }
}
