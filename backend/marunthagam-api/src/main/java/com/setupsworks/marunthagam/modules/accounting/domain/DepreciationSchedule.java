package com.setupsworks.marunthagam.modules.accounting.domain;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;

/**
 * The yearly depreciation of an asset, April to March, the first year by the days held: a fixed share of the cost less
 * the salvage value (SLM) or a share of what is left (WDV), stopping at the salvage value or after 40 years.
 */
public final class DepreciationSchedule {

    private static final int YEARS_MAX = 40;
    private static final int APRIL = 4;
    private static final BigDecimal HUNDRED = BigDecimal.valueOf(100);

    /** {@code year}: the calendar year it starts in. */
    public record Year(int year, BigDecimal opening, BigDecimal charge) {

        public BigDecimal closing() {
            return opening.subtract(charge);
        }

        public LocalDate lastDay() {
            return LocalDate.of(year + 1, APRIL, 1).minusDays(1);
        }
    }

    private DepreciationSchedule() {
    }

    public static List<Year> of(FixedAsset asset) {
        List<Year> years = new ArrayList<>();
        LocalDate bought = asset.getPurchaseDate();
        int first = bought.getMonthValue() >= APRIL ? bought.getYear() : bought.getYear() - 1;
        BigDecimal value = money(asset.getCost());
        BigDecimal floor = money(asset.getSalvage());
        for (int year = first; years.size() < YEARS_MAX && value.compareTo(floor) > 0; year++) {
            BigDecimal base = "SLM".equals(asset.getMethod()) ? asset.getCost().subtract(asset.getSalvage()) : value;
            BigDecimal charge = base.multiply(asset.getRatePct()).divide(HUNDRED, 4, RoundingMode.HALF_UP);
            if (year == first) {
                charge = byDaysHeld(charge, bought, LocalDate.of(year, APRIL, 1), LocalDate.of(year + 1, APRIL, 1));
            }
            charge = money(charge).min(value.subtract(floor));
            if (charge.signum() <= 0) {
                break;
            }
            years.add(new Year(year, value, charge));
            value = value.subtract(charge);
        }
        return years;
    }

    private static BigDecimal byDaysHeld(BigDecimal charge, LocalDate bought, LocalDate start, LocalDate next) {
        return charge.multiply(BigDecimal.valueOf(ChronoUnit.DAYS.between(bought, next)))
                .divide(BigDecimal.valueOf(ChronoUnit.DAYS.between(start, next)), 4, RoundingMode.HALF_UP);
    }

    private static BigDecimal money(BigDecimal v) {
        return v.setScale(2, RoundingMode.HALF_UP);
    }
}
