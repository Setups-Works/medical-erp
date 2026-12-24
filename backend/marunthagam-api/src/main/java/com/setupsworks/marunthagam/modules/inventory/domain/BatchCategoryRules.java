package com.setupsworks.marunthagam.modules.inventory.domain;

import java.util.Locale;

/**
 * Batch category master (IJX-03): how the text of a category is tidied and how long it may be. The limits repeat the
 * table's CHECKs (V202612141200) and the API's Bean Validation; they are the builder's choice, Prakalya to confirm.
 * They are field sizes, not business lists, so they are not configuration.
 */
public final class BatchCategoryRules {

    public static final int CODE_MAX = 30;
    public static final int NAME_MAX = 100;
    public static final int DESCRIPTION_MAX = 300;
    /** Letters, digits, hyphen, underscore or slash; spaces around it are trimmed and the code is stored upper-case. */
    public static final String CODE_PATTERN = "\\s*[A-Za-z0-9/_-]{1,30}\\s*";
    public static final String CODE_MESSAGE = "Use 1 to 30 letters, digits, hyphens, underscores or slashes.";
    public static final String NO_CONTROL = "[^\\p{Cntrl}]*";

    private BatchCategoryRules() {
    }

    /** Trimmed and upper-cased: "cold-chain " and "COLD-CHAIN" are the same code. */
    public static String code(String raw) {
        return raw.trim().toUpperCase(Locale.ROOT);
    }

    /** Trimmed with runs of spaces collapsed to one. */
    public static String tidy(String raw) {
        return raw.trim().replaceAll("\\s+", " ");
    }

    /** The description tidied; blank means none. */
    public static String description(String raw) {
        if (raw == null) {
            return null;
        }
        String s = tidy(raw);
        return s.isEmpty() ? null : s;
    }

    /** What the unique-name rule compares: lower case with every space removed. */
    public static String nameKey(String name) {
        return name.replaceAll("\\s", "").toLowerCase(Locale.ROOT);
    }
}
