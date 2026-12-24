package com.setupsworks.marunthagam.modules.returns.domain;

import java.time.LocalDate;
import java.util.Locale;

/**
 * Pure rules of the credit notes list (RET-02). No Spring, no database, so they are easy to unit test. Rules chosen by
 * the builder, Prakalya to confirm (also in the module AGENTS.md). The GST credit note time limit (R-08) is not
 * confirmed, so nothing here enforces it.
 */
public final class SalesCreditNoteRules {

    /** The shortest search text the list accepts (same as the other lists). */
    public static final int MIN_SEARCH = 2;

    private SalesCreditNoteRules() {
    }

    /** The search text trimmed with inner spaces collapsed; null when nothing was typed. */
    public static String normaliseSearch(String q) {
        if (q == null) {
            return null;
        }
        String s = q.trim().replaceAll("\\s+", " ");
        return s.isEmpty() ? null : s;
    }

    public static boolean searchTooShort(String normalised) {
        return normalised != null && normalised.length() < MIN_SEARCH;
    }

    /** One open end is fine; with both, from must not be after to. */
    public static boolean rangeValid(LocalDate from, LocalDate to) {
        return from == null || to == null || !from.isAfter(to);
    }

    /** A blank status or settlement from the query string means "no filter". */
    public static String blankToNull(String text) {
        return text == null || text.isBlank() ? null : text.trim();
    }

    /** The LIKE pattern for a typed search: case-insensitive "contains", with the wildcards escaped. */
    public static String likePattern(String search) {
        return "%" + search.toLowerCase(Locale.ROOT).replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_") + "%";
    }
}
