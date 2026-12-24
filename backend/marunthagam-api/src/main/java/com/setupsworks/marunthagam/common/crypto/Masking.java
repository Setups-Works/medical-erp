package com.setupsworks.marunthagam.common.crypto;

/** Masks sensitive values for people who may not see them (PLT-36): everything but the last four characters. */
public final class Masking {

    public static final String PERMISSION = "security.data.unmask";
    private static final char MASK = 'X';

    private Masking() {
    }

    /** A PAN (ABCDE1234F) shown as XXXXXX234F; null and blank stay as they are. */
    public static String tail(String value) {
        if (value == null || value.isBlank()) {
            return value;
        }
        int keep = Math.min(4, value.length());
        return String.valueOf(MASK).repeat(value.length() - keep) + value.substring(value.length() - keep);
    }

    /** True when {@code given} is what {@link #tail} makes of {@code current}: a masked value sent back unchanged. */
    public static boolean isMaskOf(String given, String current) {
        return given != null && current != null && given.equals(tail(current));
    }
}
