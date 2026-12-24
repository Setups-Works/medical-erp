package com.setupsworks.marunthagam.modules.sales.domain;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.List;
import java.util.regex.Pattern;

import com.setupsworks.marunthagam.common.error.MarunthagamException;

import org.springframework.http.HttpStatus;

/**
 * The money and quantity rules of a sales order, kept free of Spring beans and the database so they unit-test alone.
 * ⚠ Every limit here is this task's own (Prakalya to confirm); the DB CHECKs in V202612201200 repeat them.
 *
 * <p>A sales order is not a tax document: there is no GST and no round-off. A line amount is
 * {@code qty x rate x (100 - discount%) / 100} at 4 decimals, half up (CALCULATIONS.md section 3); free quantity (a
 * scheme) costs nothing; the subtotal is the sum of the stored 4-decimal amounts (never of rounded displays).
 */
public final class SalesOrderRules {

    /** Quantity: above 0, below 100000, up to 3 decimals (matches numeric(14,3) and ck_sales_order_line_qty). */
    public static final String QTY_PATTERN = "^(0|[1-9][0-9]{0,4})(\\.[0-9]{1,3})?$";
    public static final String QTY_MESSAGE = "Enter a quantity above 0 and below 100000, with up to 3 decimals.";
    /** Free quantity: 0 or more, below 100000, up to 3 decimals. */
    public static final String FREE_MESSAGE = "Enter a free quantity of 0 or more and below 100000, with up to 3 decimals.";
    /** Agreed rate before GST: 0 or more, below 1000000, up to 4 decimals. */
    public static final String RATE_PATTERN = "^(0|[1-9][0-9]{0,5})(\\.[0-9]{1,4})?$";
    public static final String RATE_MESSAGE = "Enter a rate of 0 or more and below 1000000, with up to 4 decimals.";
    /** Line discount percentage: 0 to 100, up to 2 decimals. */
    public static final String DISCOUNT_PATTERN = "^(100(\\.0{1,2})?|[0-9]{1,2}(\\.[0-9]{1,2})?)$";
    public static final String DISCOUNT_MESSAGE = "Enter a discount from 0 to 100, with up to 2 decimals.";
    public static final int NOTES_MAX = 500;
    public static final int REASON_MAX = 200;
    public static final int MONEY_SCALE = 4;
    public static final int QTY_SCALE = 3;
    public static final int PCT_SCALE = 2;

    private static final Pattern QTY = Pattern.compile(QTY_PATTERN);
    private static final Pattern RATE = Pattern.compile(RATE_PATTERN);
    private static final Pattern DISCOUNT = Pattern.compile(DISCOUNT_PATTERN);

    private SalesOrderRules() {
    }

    /** Parses a quantity; {@code field} (e.g. {@code lines[2].qty}) tells the screen which input to mark. */
    public static BigDecimal qty(String text, String field) {
        if (text == null || !QTY.matcher(text).matches() || new BigDecimal(text).signum() <= 0) {
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "SALES_ORDER_QTY_INVALID", QTY_MESSAGE)
                    .setProperty("field", field);
        }
        return new BigDecimal(text).setScale(QTY_SCALE, RoundingMode.UNNECESSARY);
    }

    /** Free quantity; empty means none. */
    public static BigDecimal freeQty(String text, String field) {
        if (text == null || text.isBlank()) {
            return BigDecimal.ZERO.setScale(QTY_SCALE);
        }
        if (!QTY.matcher(text).matches()) {
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "SALES_ORDER_FREE_QTY_INVALID", FREE_MESSAGE)
                    .setProperty("field", field);
        }
        return new BigDecimal(text).setScale(QTY_SCALE, RoundingMode.UNNECESSARY);
    }

    public static BigDecimal rate(String text, String field) {
        if (text == null || !RATE.matcher(text).matches()) {
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "SALES_ORDER_RATE_INVALID", RATE_MESSAGE)
                    .setProperty("field", field);
        }
        return new BigDecimal(text).setScale(MONEY_SCALE, RoundingMode.UNNECESSARY);
    }

    /** Line discount percentage; empty means none. */
    public static BigDecimal discount(String text, String field) {
        if (text == null || text.isBlank()) {
            return BigDecimal.ZERO.setScale(PCT_SCALE);
        }
        if (!DISCOUNT.matcher(text).matches()) {
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "SALES_ORDER_DISCOUNT_INVALID", DISCOUNT_MESSAGE)
                    .setProperty("field", field);
        }
        return new BigDecimal(text).setScale(PCT_SCALE, RoundingMode.UNNECESSARY);
    }

    /** qty x rate less the discount, 4 decimals half up. Same formula as the DB CHECK ck_sales_order_line_amount. */
    public static BigDecimal amount(BigDecimal qty, BigDecimal rate, BigDecimal discountPct) {
        return qty.multiply(rate).multiply(BigDecimal.valueOf(100).subtract(discountPct))
                .divide(BigDecimal.valueOf(100), MONEY_SCALE, RoundingMode.HALF_UP);
    }

    public static BigDecimal subtotal(List<BigDecimal> amounts) {
        return amounts.stream().reduce(BigDecimal.ZERO.setScale(MONEY_SCALE), BigDecimal::add);
    }

    /** The date the goods are wanted by may not be before the order date. */
    public static void checkExpectedDate(LocalDate expected, LocalDate docDate) {
        if (expected != null && expected.isBefore(docDate)) {
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "SALES_ORDER_EXPECTED_DATE_INVALID",
                    "The expected date can't be before the order date.").setProperty("field", "expectedDate");
        }
    }

    /** Trims; blank becomes null so an empty note is not stored. */
    public static String clean(String text) {
        if (text == null) {
            return null;
        }
        String t = text.strip();
        return t.isEmpty() ? null : t;
    }
}
