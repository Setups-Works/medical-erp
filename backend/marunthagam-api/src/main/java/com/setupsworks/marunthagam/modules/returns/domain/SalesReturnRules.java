package com.setupsworks.marunthagam.modules.returns.domain;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.Locale;
import java.util.Optional;
import java.util.regex.Pattern;

import com.setupsworks.marunthagam.common.error.MarunthagamException;

import org.springframework.http.HttpStatus;

/**
 * Pure rules of the sales returns history (RET-01). No Spring, no database, so they are easy to unit test.
 * Rules chosen by the builder, Prakalya to confirm (also in the module AGENTS.md).
 */
public final class SalesReturnRules {

    /** The shortest search text the list accepts (same as the other lists). */
    public static final int MIN_SEARCH = 2;

    /**
     * How a returned line is treated when the return is posted ("stock back only if saleable", RET-01). Today it is
     * only a mark on the line: nothing is restocked here.
     */
    public enum RestockState {
        SALEABLE, NOT_SALEABLE, PENDING
    }

    /** Matches the CHECK on sales_return_line.qty (above 0, below 100000) with up to 4 decimals. */
    public static final String QTY_PATTERN = "^(0|[1-9][0-9]{0,4})(\\.[0-9]{1,4})?$";
    public static final String QTY_MESSAGE = "Enter a quantity above 0 and below 100000, with up to 4 decimals.";
    /** Same as the column lengths of sales_return. */
    public static final int NOTES_MAX = 500;
    public static final int CANCEL_REASON_MAX = 200;
    public static final int CUSTOMER_NAME_MAX = 200;
    /** Money and quantities are stored as numeric(18,4). */
    public static final int SCALE = 4;

    private static final Pattern QTY = Pattern.compile(QTY_PATTERN);

    private SalesReturnRules() {
    }

    /** The quantity text as a 4-decimal number above 0; a 400 RETURNS_SALES_QTY_INVALID Problem when it is not. */
    public static BigDecimal qty(String text, String field) {
        if (text == null || !QTY.matcher(text).matches() || new BigDecimal(text).signum() <= 0) {
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "RETURNS_SALES_QTY_INVALID", QTY_MESSAGE)
                    .setProperty("field", field);
        }
        return new BigDecimal(text).setScale(SCALE, RoundingMode.UNNECESSARY);
    }

    /** A blank or missing mark is PENDING (the pharmacist has not decided); an unknown one is empty. */
    public static Optional<RestockState> restockState(String text) {
        if (text == null || text.isBlank()) {
            return Optional.of(RestockState.PENDING);
        }
        try {
            return Optional.of(RestockState.valueOf(text.trim().toUpperCase(Locale.ROOT)));
        } catch (IllegalArgumentException e) {
            return Optional.empty();
        }
    }

    /** Returned quantity x the sold line's rate, 4 decimals, HALF_UP (CALCULATIONS.md rounding). */
    public static BigDecimal taxable(BigDecimal qty, BigDecimal rate) {
        return qty.multiply(rate).setScale(SCALE, RoundingMode.HALF_UP);
    }

    /**
     * The part of a sold-line amount that belongs to the returned quantity: amount x returned / sold, 4 decimals,
     * HALF_UP. Returning the whole sold quantity gives back the sold amount exactly.
     */
    public static BigDecimal prorate(BigDecimal soldAmount, BigDecimal returnedQty, BigDecimal soldQty) {
        return soldAmount.multiply(returnedQty).divide(soldQty, SCALE, RoundingMode.HALF_UP);
    }

    /** How much of a sold line can still come back; never below 0. */
    public static BigDecimal returnable(BigDecimal soldQty, BigDecimal alreadyReturned) {
        return soldQty.subtract(alreadyReturned).max(BigDecimal.ZERO).setScale(SCALE, RoundingMode.UNNECESSARY);
    }

    /** Trimmed with runs of spaces collapsed; blank becomes null. */
    public static String clean(String text) {
        if (text == null) {
            return null;
        }
        String t = text.trim().replaceAll("\\s+", " ");
        return t.isEmpty() ? null : t;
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

    /** A blank status or reason from the query string means "no filter". */
    public static String blankToNull(String text) {
        return text == null || text.isBlank() ? null : text.trim();
    }

    /** The LIKE pattern for a typed search: case-insensitive "contains", with the wildcards escaped. */
    public static String likePattern(String search) {
        return "%" + search.toLowerCase(Locale.ROOT).replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_") + "%";
    }
}
