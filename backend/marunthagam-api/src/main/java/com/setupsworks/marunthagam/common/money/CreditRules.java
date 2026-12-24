package com.setupsworks.marunthagam.common.money;

import java.util.List;
import java.util.ArrayList;
import java.math.BigDecimal;
import java.math.RoundingMode;

/**
 * Pure credit-limit rules for the credit limit page (PTY-07): utilisation, available credit and the status of a
 * customer. No I/O, no clock. Money is exact BigDecimal, 4 places HALF_UP like the ledgers; the utilisation is a
 * percentage with 2 places. Status (mine, Prakalya to confirm), in this order: no limit set = NO_LIMIT; outstanding
 * above the limit = OVER_LIMIT; an overdue amount on a customer with credit days = OVERDUE; utilisation at or above
 * the near-limit percentage (configuration, default 80) = NEAR_LIMIT; otherwise OK. A limit of 0 means "no credit":
 * any outstanding is OVER_LIMIT.
 * <p>
 * Effective terms (PTY-12, mine, Prakalya to confirm): a customer's own credit limit and credit days win when set
 * (null = not set; an own 0 IS set: for the limit it means "no credit" and does not fall back); otherwise the
 * customer group's value is the default; otherwise none. Every reader (credit list, outstanding due dates, the credit
 * gate, the party terms read) takes its limit and days from {@link #effective}.
 */
public final class CreditRules {

    public enum Status { OK, NEAR_LIMIT, OVER_LIMIT, OVERDUE, NO_LIMIT }

    /** Where an effective value comes from. */
    public enum Source { OWN, GROUP, NONE }

    /**
     * The limit and days that apply, each with its source. {@code source()} is one word for the pair: GROUP when
     * either value comes from the group, else OWN when either is the customer's own, else NONE.
     */
    public record Effective(BigDecimal limit, Source limitSource, Integer days, Source daysSource) {
        public Source source() {
            if (limitSource == Source.GROUP || daysSource == Source.GROUP) {
                return Source.GROUP;
            }
            return limitSource == Source.OWN || daysSource == Source.OWN ? Source.OWN : Source.NONE;
        }
    }

    /** The rule a new credit bill would break. */
    public enum Breach {
        LIMIT("over their credit limit"), OVERDUE("overdue on earlier bills"),
        OPEN_BILLS("at their number of open bills"), BILL_AGE("holding a bill older than allowed");

        private final String words;

        Breach(String words) {
            this.words = words;
        }

        public String words() {
            return words;
        }
    }

    /**
     * Every rule the bill breaks. A null limit or maximum is not checked; overdue counts only when the business blocks
     * on it. A new bill is refused once the customer already holds the most open bills allowed.
     */
    public static List<Breach> breaches(BigDecimal limit, BigDecimal exposure, boolean blockOnOverdue,
            BigDecimal overdue, Integer maxOpenBills, int openBills, Integer maxBillAgeDays, Long oldestBillDays) {
        List<Breach> found = new ArrayList<>();
        if (limit != null && exposure.compareTo(limit) > 0) {
            found.add(Breach.LIMIT);
        }
        if (blockOnOverdue && overdue.signum() > 0) {
            found.add(Breach.OVERDUE);
        }
        if (maxOpenBills != null && openBills >= maxOpenBills) {
            found.add(Breach.OPEN_BILLS);
        }
        if (maxBillAgeDays != null && oldestBillDays != null && oldestBillDays > maxBillAgeDays) {
            found.add(Breach.BILL_AGE);
        }
        return found;
    }

    private static final BigDecimal HUNDRED = new BigDecimal("100");

    private CreditRules() {
    }

    /** Own value when set (0 included), else the group's, else none; each of limit and days on its own. */
    public static Effective effective(BigDecimal ownLimit, Integer ownDays, BigDecimal groupLimit, Integer groupDays) {
        BigDecimal limit = ownLimit != null ? ownLimit : groupLimit;
        Source limitSource = ownLimit != null ? Source.OWN : groupLimit != null ? Source.GROUP : Source.NONE;
        Integer days = ownDays != null ? ownDays : groupDays;
        Source daysSource = ownDays != null ? Source.OWN : groupDays != null ? Source.GROUP : Source.NONE;
        return new Effective(limit, limitSource, days, daysSource);
    }

    /** Null when there is no limit, or the limit is 0 (a percentage of nothing). */
    public static BigDecimal utilisationPct(BigDecimal limit, BigDecimal outstanding) {
        if (limit == null || limit.signum() == 0) {
            return null;
        }
        return outstanding.multiply(HUNDRED).divide(limit, 2, RoundingMode.HALF_UP);
    }

    /** Limit less outstanding: negative when over the limit. Null when there is no limit. */
    public static BigDecimal available(BigDecimal limit, BigDecimal outstanding) {
        return limit == null ? null : SupplierLedgerMaths.money(limit.subtract(outstanding));
    }

    /** Compared without dividing, so the boundary is exact: 80.00 % of 1000 is 800. */
    public static Status status(BigDecimal limit, BigDecimal outstanding, BigDecimal overdue, BigDecimal nearLimitPct) {
        if (limit == null) {
            return Status.NO_LIMIT;
        }
        if (outstanding.compareTo(limit) > 0) {
            return Status.OVER_LIMIT;
        }
        if (overdue.signum() > 0) {
            return Status.OVERDUE;
        }
        if (outstanding.signum() > 0 && outstanding.multiply(HUNDRED).compareTo(limit.multiply(nearLimitPct)) >= 0) {
            return Status.NEAR_LIMIT;
        }
        return Status.OK;
    }

    /** Biggest use first; a customer with no limit last; a 0 limit that is used counts as fully over. */
    public static BigDecimal sortKey(BigDecimal limit, BigDecimal outstanding) {
        if (limit == null) {
            return new BigDecimal("-1");
        }
        if (limit.signum() == 0) {
            return outstanding.signum() > 0 ? new BigDecimal("999999999") : BigDecimal.ZERO;
        }
        return outstanding.multiply(HUNDRED).divide(limit, 6, RoundingMode.HALF_UP);
    }
}
