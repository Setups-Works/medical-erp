package com.setupsworks.marunthagam.modules.reporting.service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;

import com.setupsworks.marunthagam.common.money.CreditRules;

/** Pure rules of the intelligence page (ANX-04, ANX-10). Each flag is a plain sum over posted bills; nothing is guessed by a model. */
final class IntelligenceRules {

    private static final BigDecimal HUNDRED = BigDecimal.valueOf(100);
    /** Two gaps are the least that say anything about a habit. */
    static final int MIN_VISITS = 3;

    private IntelligenceRules() {
    }

    enum CustomerFlag { OVER_LIMIT, NEAR_LIMIT, LAPSED, AT_RISK, DECLINING }

    enum RefillState { LATE, DUE, UPCOMING, STOPPED }

    /**
     * LAPSED: no bill for more than {@code lapsedDays}. AT_RISK: not lapsed, but away longer than {@code churnPct} percent of their usual gap.
     * DECLINING: still buying, but {@code declinePct} percent less than before. A customer can have a credit flag as well.
     */
    static List<CustomerFlag> flags(int visits, Integer usualGap, Long daysSince, BigDecimal recent, BigDecimal previous, CreditRules.Status credit, int lapsedDays, int churnPct, int declinePct) {
        List<CustomerFlag> out = new ArrayList<>();
        if (credit == CreditRules.Status.OVER_LIMIT) {
            out.add(CustomerFlag.OVER_LIMIT);
        } else if (credit == CreditRules.Status.NEAR_LIMIT) {
            out.add(CustomerFlag.NEAR_LIMIT);
        }
        if (daysSince == null) {
            return out;
        }
        if (daysSince > lapsedDays) {
            out.add(CustomerFlag.LAPSED);
        } else if (visits >= MIN_VISITS && usualGap != null && away(daysSince, usualGap, churnPct)) {
            out.add(CustomerFlag.AT_RISK);
        } else if (declining(recent, previous, declinePct)) {
            out.add(CustomerFlag.DECLINING);
        }
        return out;
    }

    static boolean declining(BigDecimal recent, BigDecimal previous, int declinePct) {
        return previous.signum() > 0 && previous.subtract(recent).multiply(HUNDRED).compareTo(previous.multiply(BigDecimal.valueOf(declinePct))) >= 0;
    }

    /** Change against before in whole percent; null when there was nothing before. */
    static String changePct(BigDecimal recent, BigDecimal previous) {
        return previous.signum() == 0 ? null : recent.subtract(previous).multiply(HUNDRED).divide(previous, 0, RoundingMode.HALF_UP).toPlainString();
    }

    /** Past the churn gap: STOPPED. Past the usual gap plus the grace: LATE. Expected within {@code soonDays}: DUE. */
    static RefillState refill(LocalDate last, int usualGap, LocalDate today, int gracePct, int churnPct, int soonDays) {
        long since = ChronoUnit.DAYS.between(last, today);
        if (away(since, usualGap, churnPct)) {
            return RefillState.STOPPED;
        }
        if (away(since, usualGap, 100 + gracePct)) {
            return RefillState.LATE;
        }
        return since + soonDays >= usualGap ? RefillState.DUE : RefillState.UPCOMING;
    }

    private static boolean away(long since, int usualGap, int pct) {
        return since * 100 > (long) usualGap * pct;
    }
}
