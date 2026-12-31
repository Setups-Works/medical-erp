package com.setupsworks.marunthagam.common.persistence;

import java.util.Locale;

/** LIKE patterns for text a person typed: {@code %}, {@code _} and the escape character are taken literally. */
public final class SearchText {

    /** Pass it as the escape character of every LIKE that uses these patterns. */
    public static final char ESCAPE = '!';

    private SearchText() {
    }

    public static String contains(String text) {
        return "%" + startsWith(text);
    }

    public static String startsWith(String text) {
        return text.toLowerCase(Locale.ROOT).replace("!", "!!").replace("%", "!%").replace("_", "!_") + "%";
    }

    /** Trimmed, runs of spaces collapsed: how master names are stored and compared. */
    public static String tidy(String text) {
        return text.trim().replaceAll("\\s+", " ");
    }
}
