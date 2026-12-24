package com.setupsworks.marunthagam.modules.purchase.domain;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.regex.Pattern;

import com.setupsworks.marunthagam.common.error.MarunthagamException;

import org.springframework.http.HttpStatus;

/**
 * The quantity, batch and date rules of a goods received note, free of Spring beans and the database so they
 * unit-test alone. ⚠ Every limit is this task's own (Prakalya to confirm); the CHECKs in V202612031800 repeat them.
 *
 * <p>A GRN is not a tax document and carries no money except the printed MRP (a reference price, not an amount).
 * Short, excess and damaged quantities are recorded as entered: there is no purchase order link yet to compare them
 * with, so nothing is derived from them.
 */
public final class GoodsReceiptRules {

    /** Quantity: 0 or more, below 100000, up to 3 decimals (matches numeric(14,3) and ck_goods_receipt_line_qty). */
    public static final String QTY_PATTERN = "^(0|[1-9][0-9]{0,4})(\\.[0-9]{1,3})?$";
    public static final String QTY_MESSAGE = "Enter a quantity of 0 or more and below 100000, with up to 3 decimals.";
    /** MRP: above 0, below 1000000, up to 4 decimals. */
    public static final String MRP_PATTERN = "^(0|[1-9][0-9]{0,5})(\\.[0-9]{1,4})?$";
    public static final String MRP_MESSAGE = "Enter an MRP above 0 and below 1000000, with up to 4 decimals.";
    public static final int BATCH_NO_MAX = 30;
    public static final int CHALLAN_NO_MAX = 40;
    public static final int NOTES_MAX = 500;
    public static final int LINE_NOTES_MAX = 200;
    public static final int REASON_MAX = 200;
    public static final int MRP_SCALE = 4;
    public static final int QTY_SCALE = 3;

    private static final Pattern QTY = Pattern.compile(QTY_PATTERN);
    private static final Pattern MRP = Pattern.compile(MRP_PATTERN);

    private GoodsReceiptRules() {
    }

    /** The quantities of one line, already parsed. */
    public record Quantities(BigDecimal received, BigDecimal free, BigDecimal shortQty, BigDecimal excess,
            BigDecimal damaged) {
    }

    /** Parses a quantity (0 allowed); {@code field} (e.g. {@code lines[2].receivedQty}) names the input to mark. */
    public static BigDecimal qty(String text, String field) {
        if (text == null || !QTY.matcher(text).matches()) {
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "PURCHASE_GRN_QTY_INVALID", QTY_MESSAGE)
                    .setProperty("field", field);
        }
        return new BigDecimal(text).setScale(QTY_SCALE, RoundingMode.UNNECESSARY);
    }

    public static BigDecimal mrp(String text, String field) {
        if (text == null || !MRP.matcher(text).matches() || new BigDecimal(text).signum() <= 0) {
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "PURCHASE_GRN_MRP_INVALID", MRP_MESSAGE)
                    .setProperty("field", field);
        }
        return new BigDecimal(text).setScale(MRP_SCALE, RoundingMode.UNNECESSARY);
    }

    /** Trimmed batch number, 1 to {@link #BATCH_NO_MAX} characters. */
    public static String batchNo(String text, String field) {
        String t = clean(text);
        if (t == null || t.length() > BATCH_NO_MAX) {
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "PURCHASE_GRN_BATCH_INVALID",
                    "Enter the batch number, up to " + BATCH_NO_MAX + " characters.").setProperty("field", field);
        }
        return t;
    }

    /**
     * Something must have arrived (received, free or damaged above 0), damaged pieces are part of what was received,
     * and a line is short or excess, never both.
     */
    public static void checkQuantities(Quantities q, String linePath) {
        if (q.received().add(q.free()).add(q.damaged()).signum() <= 0) {
            throw new MarunthagamException(HttpStatus.UNPROCESSABLE_ENTITY, "PURCHASE_GRN_NOTHING_RECEIVED",
                    "Enter a received, free or damaged quantity above 0 for this medicine.")
                    .setProperty("field", linePath + ".receivedQty");
        }
        if (q.damaged().compareTo(q.received()) > 0) {
            throw new MarunthagamException(HttpStatus.UNPROCESSABLE_ENTITY, "PURCHASE_GRN_DAMAGED_EXCEEDS_RECEIVED",
                    "Damaged quantity can't be more than the quantity received.")
                    .setProperty("field", linePath + ".damagedQty");
        }
        if (q.shortQty().signum() > 0 && q.excess().signum() > 0) {
            throw new MarunthagamException(HttpStatus.UNPROCESSABLE_ENTITY, "PURCHASE_GRN_SHORT_AND_EXCESS",
                    "A medicine can be short or excess, not both. Clear one of them.")
                    .setProperty("field", linePath + ".excessQty");
        }
    }

    /** Expiry must be after the manufacturing date; a manufacturing date can't be in the future. */
    public static void checkDates(LocalDate mfg, LocalDate expiry, LocalDate docDate, String linePath) {
        if (mfg != null && !expiry.isAfter(mfg)) {
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "PURCHASE_GRN_EXPIRY_BEFORE_MFG",
                    "The expiry date must be after the manufacturing date.").setProperty("field", linePath + ".expiryDate");
        }
        if (mfg != null && mfg.isAfter(docDate)) {
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "PURCHASE_GRN_MFG_IN_FUTURE",
                    "The manufacturing date can't be after today.").setProperty("field", linePath + ".mfgDate");
        }
    }

    /** The supplier's challan date can't be after the receipt date. */
    public static void checkChallanDate(LocalDate challanDate, LocalDate docDate) {
        if (challanDate != null && challanDate.isAfter(docDate)) {
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "PURCHASE_GRN_CHALLAN_DATE_INVALID",
                    "The challan date can't be after today.").setProperty("field", "challanDate");
        }
    }

    /** True when the expiry date was already past on the day it was received (the expiry day itself is still good) (allowed to record; posting will refuse). */
    public static boolean expiredAt(LocalDate expiry, LocalDate docDate) {
        return expiry.isBefore(docDate);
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
