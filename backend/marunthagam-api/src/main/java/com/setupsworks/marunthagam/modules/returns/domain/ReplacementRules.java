package com.setupsworks.marunthagam.modules.returns.domain;

import java.math.BigDecimal;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;

/** Replacement management rules (RET-07, RESEARCHED_ANSWERS R-70): limits and the status names. Business values that may change are in properties. */
public final class ReplacementRules {

    public static final int NOTES_MAX = 300;
    public static final int REASON_MAX = 200;
    public static final BigDecimal QTY_MAX = new BigDecimal("999999999");
    public static final List<String> STATUSES = Arrays.stream(ReplacementStatus.values()).map(Enum::name)
            .toList();

    private ReplacementRules() {
    }

    /** Blank to null, trimmed, inner whitespace folded. */
    public static String clean(String text) {
        if (text == null) {
            return null;
        }
        String t = text.trim().replaceAll("\\s+", " ");
        return t.isEmpty() ? null : t;
    }

    public static String status(String text) {
        return text == null || text.isBlank() ? null : text.trim().toUpperCase(Locale.ROOT);
    }

    /** A quantity above 0 with at most 4 decimals, as typed; null when it is not one. */
    public static BigDecimal qty(String text) {
        if (text == null || !text.trim().matches("^[0-9]{1,9}(\\.[0-9]{1,4})?$")) {
            return null;
        }
        BigDecimal v = new BigDecimal(text.trim());
        return v.signum() > 0 && v.compareTo(QTY_MAX) <= 0 ? v : null;
    }
}
