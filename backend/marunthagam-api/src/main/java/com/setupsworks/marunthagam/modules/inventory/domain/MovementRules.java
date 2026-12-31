package com.setupsworks.marunthagam.modules.inventory.domain;

import java.time.Instant;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;

/**
 * Pure rules of the stock movement history (INV-02 / RPT-04), the builder's, NOT confirmed with the BA: the period is
 * a run of whole pharmacy days (Asia/Kolkata), both ends included, so a movement at 00:00:00 IST on the first day and
 * one at 23:59:59 IST on the last day are both in. With no dates the period is the last N days ending today; with only
 * one end given the other is derived from it. The period may not be longer than a configured number of days.
 */
public final class MovementRules {

    /** {@code inventory_movement.source_type} written by an approved stock adjustment. */
    public static final String SOURCE_STOCK_ADJUSTMENT = "STOCK_ADJUSTMENT";

    private MovementRules() {
    }

    public record Period(LocalDate from, LocalDate to) {

        /** Number of days, both ends counted. */
        public long days() {
            return ChronoUnit.DAYS.between(from, to) + 1;
        }

        public boolean inverted() {
            return from.isAfter(to);
        }

        public boolean tooLong(int maxDays) {
            return days() > maxDays;
        }

        /** First instant of the period (start of the "from" day). */
        public Instant start() {
            return StockRules.startOfDay(from);
        }

        /** First instant AFTER the period (start of the day after "to"); movements are strictly before it. */
        public Instant endExclusive() {
            return StockRules.startOfDay(to.plusDays(1));
        }
    }

    /** Fills in the missing end(s): to = today, from = to minus (defaultDays - 1). Does not validate. */
    public static Period period(LocalDate from, LocalDate to, LocalDate today, int defaultDays) {
        LocalDate end = to != null ? to : today;
        LocalDate start = from != null ? from : end.minusDays(defaultDays - 1L);
        return new Period(start, end);
    }

    public static boolean isInward(java.math.BigDecimal qtyChange) {
        return qtyChange.signum() > 0;
    }
}
