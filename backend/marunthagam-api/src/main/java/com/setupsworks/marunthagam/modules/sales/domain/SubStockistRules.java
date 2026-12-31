package com.setupsworks.marunthagam.modules.sales.domain;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.regex.Pattern;

/** Field and money rules of sub-stockist accounting (WHS-18); mirrored by packages/validation subStockist.ts. */
public final class SubStockistRules {

    public static final String QTY_PATTERN = "^(0|[1-9][0-9]{0,4})(\\.[0-9]{1,3})?$";
    public static final String QTY_MESSAGE = "Enter a quantity below 1,00,000 with up to 3 decimals.";
    public static final String RATE_PATTERN = "^(0|[1-9][0-9]{0,5})(\\.[0-9]{1,2})?$";
    public static final String RATE_MESSAGE = "Enter a rate below 10,00,000 with up to 2 decimals.";
    public static final String PERCENT_PATTERN = "^(0|[1-9][0-9]?|100)(\\.[0-9]{1,2})?$";
    public static final String PERCENT_MESSAGE = "Enter a percent from 0 to 100 with up to 2 decimals.";
    public static final int TERRITORY_MAX = 100;
    public static final int NOTES_MAX = 500;
    public static final int SOLD_TO_MAX = 150;
    public static final int REFERENCE_MAX = 40;
    public static final int BATCH_MAX = 40;
    public static final int REASON_MAX = 200;
    public static final int MAX_LINES = 200;

    private static final BigDecimal HUNDRED = BigDecimal.valueOf(100);

    private SubStockistRules() {
    }

    /** The number the text stands for, or null when it doesn't match the pattern. */
    public static BigDecimal parse(String text, String pattern) {
        String v = text == null ? "" : text.trim();
        return Pattern.matches(pattern, v) ? new BigDecimal(v) : null;
    }

    /** A commission percent from 0 to 100, or null. */
    public static BigDecimal percent(String text) {
        BigDecimal v = parse(text, PERCENT_PATTERN);
        return v == null || v.compareTo(HUNDRED) > 0 ? null : v;
    }

    /** Free goods carry no value. */
    public static BigDecimal amount(BigDecimal qty, BigDecimal rate) {
        return qty.multiply(rate).setScale(2, RoundingMode.HALF_UP);
    }

    public static BigDecimal commission(BigDecimal secondaryValue, BigDecimal percent) {
        return secondaryValue.multiply(percent).divide(HUNDRED, 2, RoundingMode.HALF_UP);
    }

    public static boolean overlaps(LocalDate from, LocalDate to, LocalDate otherFrom, LocalDate otherTo) {
        return !from.isAfter(otherTo) && !otherFrom.isAfter(to);
    }
}
