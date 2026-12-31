package com.setupsworks.marunthagam.modules.taxation.domain;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.regex.Pattern;

import com.setupsworks.marunthagam.common.error.MarunthagamException;

import org.springframework.http.HttpStatus;

/**
 * The shape rules of a GST rate row and an HSN row, in one place so the service (layer 3) and the tests share them.
 * These are format and range rules, not tax rates: no statutory value appears here. The choices are this task's own
 * (Prakalya to confirm): a percentage is 0 to 100 with at most 2 decimals (VALIDATION_AND_BUSINESS_RULES.md section 4)
 * and an HSN is 4, 6 or 8 digits.
 */
public final class TaxRules {

    /** 0 to 100, up to 2 decimals, plain digits (no sign, no exponent, no spaces). */
    public static final String PERCENT_PATTERN = "^(100(\\.0{1,2})?|[0-9]{1,2}(\\.[0-9]{1,2})?)$";
    public static final String PERCENT_MESSAGE = "Enter a percentage from 0 to 100 with up to 2 decimals.";
    public static final String HSN_PATTERN = "^[0-9]{4}([0-9]{2}){0,2}$";
    public static final String HSN_MESSAGE = "Enter a 4, 6 or 8 digit HSN code.";
    /** The scale the API shows percentages at (the database keeps 4 for later calculations). */
    public static final int PERCENT_SCALE = 2;

    private static final Pattern PERCENT = Pattern.compile(PERCENT_PATTERN);
    private static final Pattern HSN = Pattern.compile(HSN_PATTERN);

    private TaxRules() {
    }

    /** Parses a percentage the client sent; 400 TAX_PERCENT_INVALID (with the field) when it isn't 0 to 100 with 2 decimals. */
    public static BigDecimal percent(String field, String text) {
        if (text == null || !PERCENT.matcher(text).matches()) {
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "TAX_PERCENT_INVALID", PERCENT_MESSAGE)
                    .setProperty("field", field);
        }
        return new BigDecimal(text).setScale(PERCENT_SCALE, RoundingMode.HALF_UP);
    }

    /** A percentage as the API prints it: "7.50". */
    public static String show(BigDecimal percent) {
        return percent.setScale(PERCENT_SCALE, RoundingMode.HALF_UP).toPlainString();
    }

    public static String hsn(String text) {
        String hsn = text == null ? "" : text.trim();
        if (!HSN.matcher(hsn).matches()) {
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "TAX_HSN_INVALID", HSN_MESSAGE).setProperty("field", "hsn");
        }
        return hsn;
    }

    /** The end date may be the start date itself (a one-day row) but never before it. 400 TAX_PERIOD_INVALID. */
    public static void period(LocalDate from, LocalDate to) {
        if (to != null && to.isBefore(from)) {
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "TAX_PERIOD_INVALID",
                    "The end date can't be before the start date.").setProperty("field", "validTo");
        }
    }

    /** True when two periods share at least one day; a null end means "until further notice". */
    public static boolean overlaps(LocalDate fromA, LocalDate toA, LocalDate fromB, LocalDate toB) {
        boolean aStartsBeforeBEnds = toB == null || !fromA.isAfter(toB);
        boolean bStartsBeforeAEnds = toA == null || !fromB.isAfter(toA);
        return aStartsBeforeBEnds && bStartsBeforeAEnds;
    }

    /** True when {@code day} falls inside the period (end inclusive). */
    public static boolean covers(LocalDate from, LocalDate to, LocalDate day) {
        return !day.isBefore(from) && (to == null || !day.isAfter(to));
    }
}
