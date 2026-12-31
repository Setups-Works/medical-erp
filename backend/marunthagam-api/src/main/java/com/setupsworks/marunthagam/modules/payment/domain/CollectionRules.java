package com.setupsworks.marunthagam.modules.payment.domain;

import java.math.BigDecimal;
import java.util.List;

/**
 * Collection tagging (WHS-21): the maths and limits of a collection sheet. No Spring, no database. A collection entry is
 * what the collector reports; it never changes an invoice's balance (the receipt does that), so the only figures here
 * are assigned (the bill's open amount when it was tagged) and collected (the sum of the entries on the line).
 */
public final class CollectionRules {

    public static final int NOTES_MAX = 300;
    public static final int REFERENCE_MAX = 40;
    public static final int ENTRY_NOTE_MAX = 200;
    public static final int REASON_MAX = 200;

    public enum Status {
        OPEN, CLOSED, CANCELLED;

        public boolean isOpen() {
            return this == OPEN;
        }
    }

    /** One line's figures. */
    public record Figures(BigDecimal assigned, BigDecimal collected) {
        public BigDecimal remaining() {
            return assigned.subtract(collected).max(BigDecimal.ZERO);
        }
    }

    private CollectionRules() {
    }

    /** True when {@code amount} fits in what is still to collect on the line. */
    public static boolean fits(Figures line, BigDecimal amount) {
        return amount.compareTo(line.remaining()) <= 0;
    }

    public static BigDecimal sum(List<BigDecimal> amounts) {
        return amounts.stream().reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    /** Collected as a whole percent of assigned (0 when nothing was assigned). */
    public static int percent(BigDecimal assigned, BigDecimal collected) {
        if (assigned.signum() <= 0) {
            return 0;
        }
        return collected.multiply(BigDecimal.valueOf(100)).divide(assigned, 0, java.math.RoundingMode.DOWN).intValue();
    }
}
