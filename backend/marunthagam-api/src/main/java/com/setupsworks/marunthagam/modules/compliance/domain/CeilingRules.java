package com.setupsworks.marunthagam.modules.compliance.domain;

import java.math.BigDecimal;
import java.math.RoundingMode;

/**
 * The NPPA / DPCO ceiling price check (CMP-12, CALCULATIONS.md section 19). Pure BigDecimal maths, no double anywhere.
 *
 * <p>RULES NOT CONFIRMED (R-21; Prakalya to confirm): the ceiling is per the medicine's pack, excluding GST, in the same
 * unit as the batch MRP. A batch MRP includes GST, so {@code mrpExGst = mrp / (1 + rate / 100)} at 4 decimals HALF_UP;
 * cess is not taken out (not confirmed either). The batch is OVER when that is above the ceiling, else WITHIN; with no
 * GST rate on the date it is NO_RATE and nothing is guessed. The check is advisory.
 */
public final class CeilingRules {

    /** Anything but control characters. */
    public static final String TEXT_PATTERN = "[^\\p{Cntrl}]*";
    public static final String TEXT_MESSAGE = "Remove line breaks and other control characters.";

    private static final int SCALE = 4;
    private static final BigDecimal HUNDRED = BigDecimal.valueOf(100);

    private CeilingRules() {
    }

    public enum Result { OVER, WITHIN, NO_RATE }

    /** {@code mrpExGst} and {@code excess} are null for NO_RATE; {@code excess} is zero for WITHIN. */
    public record Check(Result result, BigDecimal mrpExGst, BigDecimal excess) {
    }

    /** Trimmed with runs of spaces collapsed; blank becomes null. */
    public static String tidy(String text) {
        if (text == null || text.isBlank()) {
            return null;
        }
        return text.strip().replaceAll("\\s+", " ");
    }

    /** {@code ratePercent} null means the medicine has no GST rate on the date. */
    public static Check check(BigDecimal mrp, BigDecimal ratePercent, BigDecimal ceiling) {
        if (ratePercent == null) {
            return new Check(Result.NO_RATE, null, null);
        }
        BigDecimal divisor = BigDecimal.ONE.add(ratePercent.divide(HUNDRED, 10, RoundingMode.HALF_UP));
        BigDecimal exGst = mrp.divide(divisor, SCALE, RoundingMode.HALF_UP);
        BigDecimal limit = ceiling.setScale(SCALE, RoundingMode.HALF_UP);
        if (exGst.compareTo(limit) > 0) {
            return new Check(Result.OVER, exGst, exGst.subtract(limit));
        }
        return new Check(Result.WITHIN, exGst, BigDecimal.ZERO.setScale(SCALE));
    }
}
