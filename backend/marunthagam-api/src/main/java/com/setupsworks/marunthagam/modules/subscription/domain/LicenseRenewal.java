package com.setupsworks.marunthagam.modules.subscription.domain;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;

/** LIC-10 (R-38): when a new key takes over, and what the unused days of the old plan are worth. Pure maths. */
public final class LicenseRenewal {

    /** The dates the new license runs on. */
    public record Term(LocalDate startsOn, LocalDate endsOn) {
    }

    private LicenseRenewal() {
    }

    /**
     * A renewal (same plan) of a license that is still running starts the day after it ends and keeps its own length,
     * so no paid day is lost. Anything else (an upgrade, or the old one has ended) starts on the key's own date.
     */
    public static Term term(boolean samePlan, LocalDate oldEndsOn, LocalDate keyStartsOn, LocalDate keyEndsOn,
            LocalDate today) {
        if (samePlan && !oldEndsOn.isBefore(today) && !keyStartsOn.isAfter(oldEndsOn)) {
            LocalDate start = oldEndsOn.plusDays(1);
            return new Term(start, start.plusDays(ChronoUnit.DAYS.between(keyStartsOn, keyEndsOn)));
        }
        return new Term(keyStartsOn, keyEndsOn);
    }

    /** {@code price} times the share of the old term (both ends counted) still unused on the takeover day. */
    public static BigDecimal proRataCredit(BigDecimal price, LocalDate oldStartsOn, LocalDate oldEndsOn,
            LocalDate takeover) {
        long total = ChronoUnit.DAYS.between(oldStartsOn, oldEndsOn) + 1;
        LocalDate from = takeover.isBefore(oldStartsOn) ? oldStartsOn : takeover;
        long unused = Math.max(0, ChronoUnit.DAYS.between(from, oldEndsOn) + 1);
        return price.multiply(BigDecimal.valueOf(unused)).divide(BigDecimal.valueOf(total), 2, RoundingMode.HALF_UP);
    }
}
