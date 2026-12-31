package com.setupsworks.marunthagam.modules.returns.domain;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.regex.Pattern;

import com.setupsworks.marunthagam.common.error.MarunthagamException;

import org.springframework.http.HttpStatus;

/**
 * Field rules of a supplier claim, free of Spring beans and the database so they unit-test alone. ⚠ Every limit is this
 * task's own (Prakalya to confirm); the CHECKs in V202612081000 repeat them. Money is exact: BigDecimal, 4 decimals.
 */
public final class SupplierClaimRules {

    /** Quantity: above 0, below 100000, up to 3 decimals (numeric(14,3) and ck_supplier_claim_line_qty). */
    public static final String QTY_PATTERN = "^(0|[1-9][0-9]{0,4})(\\.[0-9]{1,3})?$";
    public static final String QTY_MESSAGE = "Enter a quantity above 0 and below 100000, with up to 3 decimals.";
    /** Rate claimed per unit: above 0, below 1000000, up to 4 decimals. */
    public static final String RATE_PATTERN = "^(0|[1-9][0-9]{0,5})(\\.[0-9]{1,4})?$";
    public static final String RATE_MESSAGE = "Enter a rate above 0 and below 1000000, with up to 4 decimals.";
    /** Credit amount: above 0, below 10000000000, up to 4 decimals. */
    public static final String AMOUNT_PATTERN = "^(0|[1-9][0-9]{0,9})(\\.[0-9]{1,4})?$";
    public static final String AMOUNT_MESSAGE = "Enter an amount above 0, with up to 4 decimals.";
    public static final int BATCH_NO_MAX = 30;
    public static final int NOTES_MAX = 500;
    public static final int LINE_NOTES_MAX = 200;
    public static final int REASON_MAX = 200;
    public static final int CREDIT_NOTE_NO_MAX = 40;
    public static final int MONEY_SCALE = 4;
    public static final int QTY_SCALE = 3;

    private static final Pattern QTY = Pattern.compile(QTY_PATTERN);
    private static final Pattern RATE = Pattern.compile(RATE_PATTERN);
    private static final Pattern AMOUNT = Pattern.compile(AMOUNT_PATTERN);

    private SupplierClaimRules() {
    }

    public static BigDecimal qty(String text, String field) {
        if (text == null || !QTY.matcher(text).matches() || new BigDecimal(text).signum() <= 0) {
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "RETURNS_CLAIM_QTY_INVALID", QTY_MESSAGE)
                    .setProperty("field", field);
        }
        return new BigDecimal(text).setScale(QTY_SCALE, RoundingMode.UNNECESSARY);
    }

    public static BigDecimal rate(String text, String field) {
        if (text == null || !RATE.matcher(text).matches() || new BigDecimal(text).signum() <= 0) {
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "RETURNS_CLAIM_RATE_INVALID", RATE_MESSAGE)
                    .setProperty("field", field);
        }
        return new BigDecimal(text).setScale(MONEY_SCALE, RoundingMode.UNNECESSARY);
    }

    public static BigDecimal creditAmount(String text) {
        if (text == null || !AMOUNT.matcher(text).matches() || new BigDecimal(text).signum() <= 0) {
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "RETURNS_CLAIM_CREDIT_AMOUNT_INVALID", AMOUNT_MESSAGE)
                    .setProperty("field", "creditAmount");
        }
        return new BigDecimal(text).setScale(MONEY_SCALE, RoundingMode.UNNECESSARY);
    }

    /** What the line is worth: quantity times the rate claimed, kept to 4 decimals (half up). */
    public static BigDecimal amount(BigDecimal qty, BigDecimal rate) {
        return qty.multiply(rate).setScale(MONEY_SCALE, RoundingMode.HALF_UP);
    }

    public static String batchNo(String text, String field) {
        String t = clean(text);
        if (t == null || t.length() > BATCH_NO_MAX) {
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "RETURNS_CLAIM_BATCH_INVALID",
                    "Enter the batch number, up to " + BATCH_NO_MAX + " characters.").setProperty("field", field);
        }
        return t;
    }

    /** The supplier's credit note can't be dated in the future, nor before the claim was raised. */
    public static void checkCreditNoteDate(LocalDate creditNoteDate, LocalDate claimDate, LocalDate today) {
        if (creditNoteDate == null) {
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "RETURNS_CLAIM_CREDIT_DATE_INVALID",
                    "Enter the date on the supplier's credit note.").setProperty("field", "creditNoteDate");
        }
        if (creditNoteDate.isAfter(today)) {
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "RETURNS_CLAIM_CREDIT_DATE_INVALID",
                    "The credit note date can't be after today.").setProperty("field", "creditNoteDate");
        }
        if (creditNoteDate.isBefore(claimDate)) {
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "RETURNS_CLAIM_CREDIT_DATE_INVALID",
                    "The credit note date can't be before the claim was raised.").setProperty("field", "creditNoteDate");
        }
    }

    /** Duplicate key of a line: medicine + batch (case and edge spaces ignored) + expiry. */
    public static String lineKey(Object itemId, String batchNo, LocalDate expiry) {
        return itemId + "|" + batchNo.strip().toLowerCase(java.util.Locale.ROOT) + "|" + expiry;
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
