package com.setupsworks.marunthagam.modules.taxation.domain;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Rules of a bulk GST rate change (GST-15), pure so they are unit tested without a database.
 *
 * <p><b>Builder's rules, not confirmed (R-50 is "CA to confirm"; questions on Hub #1128):</b> the change date is the
 * business's today or later; 1 to 200 HSN codes, each once; an HSN already at the new rate, or with a rate starting
 * on or after the change date, can't be changed. Tax follows the invoice date: the hsn_tax rows are effective-dated,
 * so bills dated on or after the change date pick the new rate once billing reads them.
 */
public final class RateChangeRules {

    public static final int MAX_HSNS = 200;
    public static final int NOTES_MAX = 200;
    /** Stock quantities and values are shown at the ledger's scale (numeric(18,4)). */
    public static final int AMOUNT_SCALE = 4;

    private static final ZoneId BUSINESS_ZONE = ZoneId.of("Asia/Kolkata");

    private RateChangeRules() {
    }

    /** The pharmacy's calendar day. */
    public static LocalDate today(Clock clock) {
        return LocalDate.now(clock.withZone(BUSINESS_ZONE));
    }

    /** The first HSN that appears twice, or null. */
    public static String firstDuplicate(List<String> hsns) {
        Set<String> seen = new HashSet<>();
        for (String h : hsns) {
            if (!seen.add(h)) {
                return h;
            }
        }
        return null;
    }

    /**
     * Where one HSN stands. {@code currentRate} / {@code currentCess} are its rate on the change date (null when it has
     * none); {@code laterStart} is true when one of its rows starts on or after the change date.
     */
    public static RateChangeStatus status(BigDecimal currentRate, BigDecimal currentCess, boolean laterStart,
            BigDecimal newRate, BigDecimal newCess) {
        if (laterStart) {
            return RateChangeStatus.LATER_RATE;
        }
        if (currentRate == null) {
            return RateChangeStatus.NEW;
        }
        return currentRate.compareTo(newRate) == 0 && currentCess.compareTo(newCess) == 0 ? RateChangeStatus.SAME
                : RateChangeStatus.CHANGE;
    }

    public static String amount(BigDecimal v) {
        return (v == null ? BigDecimal.ZERO : v).setScale(AMOUNT_SCALE, RoundingMode.HALF_UP).toPlainString();
    }
}
