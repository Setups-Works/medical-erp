package com.setupsworks.marunthagam.modules.sales.domain;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.regex.Pattern;

import com.setupsworks.marunthagam.common.error.ErrorKind;
import com.setupsworks.marunthagam.common.error.MarunthagamException;

/**
 * The field rules of a held bill, free of Spring beans and the database so they unit-test alone. Every limit is this
 * task's own (Prakalya to confirm); the CHECKs in V202612083000 repeat them. A held bill does no price or tax maths:
 * quantities, MRP, rate and discount are kept exactly as the POS sent them (a snapshot) and never recomputed.
 */
public final class HeldBillRules {

    public static final int LABEL_MAX = 60;
    public static final int NOTES_MAX = 200;
    public static final int CUSTOMER_NAME_MAX = 200;
    public static final int SCALE = 4;
    public static final int SEARCH_MIN = 2;

    /** Quantity and free quantity: below 100000, up to 4 decimals (numeric(18,4), ck_held_bill_line_qty). */
    public static final String QTY_PATTERN = "^(0|[1-9][0-9]{0,4})(\\.[0-9]{1,4})?$";
    public static final String QTY_MESSAGE = "Enter a quantity below 100000, with up to 4 decimals.";
    /** MRP and rate: 0 or more, below 10 million, up to 4 decimals. */
    public static final String MONEY_PATTERN = "^(0|[1-9][0-9]{0,6})(\\.[0-9]{1,4})?$";
    public static final String MONEY_MESSAGE = "Enter an amount of 0 or more and below 10000000, with up to 4 decimals.";
    /** Discount percent: 0 to 100, up to 4 decimals. */
    public static final String PERCENT_PATTERN = "^(100(\\.0{1,4})?|(0|[1-9][0-9]?)(\\.[0-9]{1,4})?)$";
    public static final String PERCENT_MESSAGE = "Enter a discount from 0 to 100, with up to 4 decimals.";
    /** No control characters (tab, newline, ...) in a typed one-line text. */
    public static final String NO_CONTROL = "[^\\p{Cntrl}]*";
    public static final String NO_CONTROL_MESSAGE = "Remove special characters.";

    private static final Pattern QTY = Pattern.compile(QTY_PATTERN);
    private static final Pattern MONEY = Pattern.compile(MONEY_PATTERN);
    private static final Pattern PERCENT = Pattern.compile(PERCENT_PATTERN);
    private static final Pattern CONTROL = Pattern.compile("\\p{Cntrl}");

    private HeldBillRules() {
    }

    /** A one-line text: trimmed, runs of spaces collapsed, blank = none. Too long or with control characters = 400. */
    public static String text(String raw, int max, String code, String field, String what) {
        if (raw == null) {
            return null;
        }
        if (CONTROL.matcher(raw).find()) {
            throw bad(code, "Remove special characters from the " + what + ".", field);
        }
        String t = raw.replaceAll(" +", " ").trim();
        if (t.isEmpty()) {
            return null;
        }
        if (t.length() > max) {
            throw bad(code, "Keep the " + what + " under " + (max + 1) + " characters.", field);
        }
        return t;
    }

    /** Quantity above 0. */
    public static BigDecimal qty(String text, String field) {
        BigDecimal v = parse(text, QTY, "SALES_HELD_QTY_INVALID", QTY_MESSAGE, field);
        if (v == null || v.signum() <= 0) {
            throw bad("SALES_HELD_QTY_INVALID", QTY_MESSAGE, field);
        }
        return v;
    }

    /** Free quantity: 0 or more; not sent = 0. */
    public static BigDecimal freeQty(String text, String field) {
        BigDecimal v = parse(text, QTY, "SALES_HELD_FREE_QTY_INVALID", QTY_MESSAGE, field);
        return v == null ? BigDecimal.ZERO.setScale(SCALE) : v;
    }

    /** MRP or rate; not sent = null (the POS works it out at the counter). */
    public static BigDecimal money(String text, String field) {
        return parse(text, MONEY, "SALES_HELD_AMOUNT_INVALID", MONEY_MESSAGE, field);
    }

    public static BigDecimal percent(String text, String field) {
        return parse(text, PERCENT, "SALES_HELD_DISCOUNT_INVALID", PERCENT_MESSAGE, field);
    }

    /** Decimal text for the screens: as sent, without padding zeros ("12.5", not "12.5000"); null stays null. */
    public static String plain(BigDecimal v) {
        if (v == null) {
            return null;
        }
        BigDecimal s = v.stripTrailingZeros();
        return (s.scale() < 0 ? s.setScale(0, RoundingMode.UNNECESSARY) : s).toPlainString();
    }

    private static BigDecimal parse(String text, Pattern pattern, String code, String message, String field) {
        if (text == null || text.isBlank()) {
            return null;
        }
        String t = text.trim();
        if (!pattern.matcher(t).matches()) {
            throw bad(code, message, field);
        }
        return new BigDecimal(t).setScale(SCALE, RoundingMode.UNNECESSARY);
    }

    private static MarunthagamException bad(String code, String message, String field) {
        return new MarunthagamException(ErrorKind.INVALID, code, message).setProperty("field", field);
    }
}
