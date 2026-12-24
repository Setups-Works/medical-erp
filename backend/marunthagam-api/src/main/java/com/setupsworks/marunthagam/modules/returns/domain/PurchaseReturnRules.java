package com.setupsworks.marunthagam.modules.returns.domain;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.regex.Pattern;

import com.setupsworks.marunthagam.common.error.MarunthagamException;

import org.springframework.http.HttpStatus;

/**
 * Field rules of a draft purchase return. The patterns match the database CHECKs.
 *
 * <p>⚠ Rules set here, Prakalya to confirm: the rate is typed, above 0, per unit and before GST; the amount is
 * quantity x rate; no GST is entered or worked out on a draft.
 */
public final class PurchaseReturnRules {

    public static final String QTY_PATTERN = "^(0|[1-9][0-9]{0,4})(\\.[0-9]{1,3})?$";
    public static final String QTY_MESSAGE = "Enter a quantity above 0 and below 100000, with up to 3 decimals.";
    public static final String RATE_PATTERN = "^(0|[1-9][0-9]{0,5})(\\.[0-9]{1,4})?$";
    public static final String RATE_MESSAGE = "Enter a rate above 0 and below 1000000, with up to 4 decimals.";
    public static final int NOTES_MAX = 500;
    public static final int CANCEL_REASON_MAX = 200;

    private static final Pattern QTY = Pattern.compile(QTY_PATTERN);
    private static final Pattern RATE = Pattern.compile(RATE_PATTERN);

    private PurchaseReturnRules() {
    }

    public static BigDecimal qty(String text, String field) {
        return positive(text, QTY, 3, "RETURNS_QTY_INVALID", QTY_MESSAGE, field);
    }

    public static BigDecimal rate(String text, String field) {
        return positive(text, RATE, 4, "RETURNS_RATE_INVALID", RATE_MESSAGE, field);
    }

    /** Quantity x rate at 4 decimals, half up. */
    public static BigDecimal amount(BigDecimal qty, BigDecimal rate) {
        return qty.multiply(rate).setScale(4, RoundingMode.HALF_UP);
    }

    /** Trimmed with runs of spaces collapsed; blank becomes null. */
    public static String clean(String text) {
        if (text == null) {
            return null;
        }
        String t = text.trim().replaceAll("\\s+", " ");
        return t.isEmpty() ? null : t;
    }

    private static BigDecimal positive(String text, Pattern pattern, int scale, String code, String message,
            String field) {
        if (text == null || !pattern.matcher(text).matches() || new BigDecimal(text).signum() <= 0) {
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, code, message).setProperty("field", field);
        }
        return new BigDecimal(text).setScale(scale, RoundingMode.UNNECESSARY);
    }
}
