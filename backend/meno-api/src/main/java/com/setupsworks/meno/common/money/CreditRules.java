package com.setupsworks.meno.common.money;

import java.math.BigDecimal;
import java.math.RoundingMode;

/**
 * Pure credit-limit rules for the credit limit page (PTY-07): utilisation, available credit and the status of a
 * customer. No I/O, no clock. Money is exact BigDecimal, 4 places HALF_UP like the ledgers; the utilisation is a
 * percentage with 2 places. Status (mine, Prakalya to confirm), in this order: no limit set = NO_LIMIT; outstanding
 * above the limit = OVER_LIMIT; an overdue amount on a customer with credit days = OVERDUE; utilisation at or above
 * the near-limit percentage (configuration, default 80) = NEAR_LIMIT; otherwise OK. A limit of 0 means "no credit":
 * any outstanding is OVER_LIMIT.
 */
public final class CreditRules {

    public enum Status { OK, NEAR_LIMIT, OVER_LIMIT, OVERDUE, NO_LIMIT }

    private static final BigDecimal HUNDRED = new BigDecimal("100");

    private CreditRules() {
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
