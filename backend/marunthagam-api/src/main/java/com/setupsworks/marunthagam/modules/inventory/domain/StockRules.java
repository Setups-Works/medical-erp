package com.setupsworks.marunthagam.modules.inventory.domain;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;

/**
 * Expiry and valuation rules of the stock read side, pure so they are unit tested without a database.
 *
 * <p>Expiry (CALCULATIONS.md section 18): the date is stored as the last day of the expiry month; a batch is expired
 * when {@code days_left < 0} and near expiry when {@code days_left <= near_expiry_days}. The window itself is
 * configuration ({@code meno.inventory.near-expiry-days}), passed in.
 *
 * <p>Valuation (INV-10): <b>the builder's rule, not confirmed with the BA.</b> Each batch is valued at the cost it came
 * in at: {@code qty x unit cost}, where the unit cost is the batch's landed cost (free goods already included) and,
 * when there is none, its purchase rate. That equals FIFO by batch. The documented default, weighted average per item
 * and branch (company setting {@code inventory.valuation}), is not built.
 */
public final class StockRules {

    /** Stock is valued to the precision every money column has (numeric(18,4)). */
    public static final int MONEY_SCALE = 4;

    /** "Today" for expiry is the pharmacy's calendar day, not UTC's. */
    private static final ZoneId BUSINESS_ZONE = ZoneId.of("Asia/Kolkata");

    private StockRules() {
    }

    public static LocalDate today(Clock clock) {
        return LocalDate.now(clock.withZone(BUSINESS_ZONE));
    }

    /** The first instant of a pharmacy calendar day, for filtering timestamps by date. */
    public static java.time.Instant startOfDay(LocalDate day) {
        return day.atStartOfDay(BUSINESS_ZONE).toInstant();
    }

    public static long daysToExpiry(LocalDate expiryDate, LocalDate today) {
        return ChronoUnit.DAYS.between(today, expiryDate);
    }

    public static ExpiryState expiryState(LocalDate expiryDate, LocalDate today, int nearExpiryDays) {
        long daysLeft = daysToExpiry(expiryDate, today);
        if (daysLeft < 0) {
            return ExpiryState.EXPIRED;
        }
        return daysLeft <= nearExpiryDays ? ExpiryState.NEAR_EXPIRY : ExpiryState.OK;
    }

    /** The last day that still counts as near expiry; the stock queries compare expiry dates with it. */
    public static LocalDate nearExpiryLimit(LocalDate today, int nearExpiryDays) {
        return today.plusDays(nearExpiryDays);
    }

    /** Landed cost, else purchase rate, else null (the cost of this batch is not known). */
    public static BigDecimal unitCost(BigDecimal landedCost, BigDecimal purchaseRate) {
        return landedCost != null ? landedCost : purchaseRate;
    }

    /** qty x unit cost rounded half-up to 4 dp; a batch with no known cost has no value (null). */
    public static BigDecimal batchValue(BigDecimal qty, BigDecimal unitCost) {
        if (unitCost == null) {
            return null;
        }
        return qty.multiply(unitCost).setScale(MONEY_SCALE, RoundingMode.HALF_UP);
    }

    /** Exact decimal text with 4 dp, never a JSON number. */
    public static String text(BigDecimal value) {
        return value.setScale(MONEY_SCALE, RoundingMode.HALF_UP).toPlainString();
    }
}
