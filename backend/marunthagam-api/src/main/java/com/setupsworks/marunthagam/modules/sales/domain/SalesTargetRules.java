package com.setupsworks.marunthagam.modules.sales.domain;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Comparator;
import java.util.List;
import java.util.regex.Pattern;

/** Rules of sales targets and incentive slabs (WHS-22), pure so they are unit tested without a database. */
public final class SalesTargetRules {

    /** Same patterns and messages as packages/validation salesTarget.ts; the limits are the columns' CHECKs. */
    public static final String AMOUNT_PATTERN = "^(0|[1-9][0-9]{0,9})(\\.[0-9]{1,2})?$";
    public static final String AMOUNT_MESSAGE = "Enter a number above 0, with up to 2 decimals.";
    public static final String FROM_PATTERN = "^(0|[1-9][0-9]{0,3})(\\.[0-9]{1,2})?$";
    public static final String FROM_MESSAGE = "Enter a percent of the target above 0 and up to 1000.";
    public static final String REWARD_PERCENT_MESSAGE = "Enter a percent above 0 and up to 100.";
    public static final int NOTES_MAX = 200;
    public static final int AREA_MAX = 100;
    public static final int MAX_SLABS = 10;

    private static final BigDecimal HUNDRED = BigDecimal.valueOf(100);
    private static final BigDecimal FROM_MAX = BigDecimal.valueOf(1000);
    private static final Pattern AMOUNT = Pattern.compile(AMOUNT_PATTERN);

    /** From {@code fromPercent} of the target on, {@code reward} is earned: a percent, or an amount for FIXED. */
    public record Slab(BigDecimal fromPercent, BigDecimal reward) {
    }

    private SalesTargetRules() {
    }

    /** The number in the text, or null when it is blank, 0, too big or has more than 2 decimals. */
    public static BigDecimal amount(String text) {
        if (text == null || !AMOUNT.matcher(text.trim()).matches()) {
            return null;
        }
        BigDecimal v = new BigDecimal(text.trim());
        return v.signum() > 0 ? v : null;
    }

    public static boolean validFrom(BigDecimal fromPercent) {
        return fromPercent != null && fromPercent.signum() > 0 && fromPercent.compareTo(FROM_MAX) <= 0;
    }

    public static boolean validReward(IncentiveType type, BigDecimal reward) {
        return reward != null && reward.signum() > 0 && (type == IncentiveType.FIXED || reward.compareTo(HUNDRED) <= 0);
    }

    /** Achieved as a percent of the target, cut (not rounded) to 2 decimals so 99.999 never reads as 100; never below 0. */
    public static BigDecimal percent(BigDecimal achieved, BigDecimal target) {
        return achieved.max(BigDecimal.ZERO).multiply(HUNDRED).divide(target, 2, RoundingMode.DOWN);
    }

    public static boolean reached(BigDecimal achieved, BigDecimal target) {
        return achieved.compareTo(target) >= 0;
    }

    /**
     * What the slabs pay, rounded once to paise. {@code achieved} is in the target's own measure and decides which slabs are
     * reached (compared exactly, not on the shown percent); {@code netSales} is the value the percents are taken of.
     */
    public static BigDecimal incentive(IncentiveType type, List<Slab> slabs, BigDecimal target, BigDecimal achieved, BigDecimal netSales) {
        BigDecimal earned = BigDecimal.ZERO;
        if (type != null && netSales.signum() > 0) {
            List<Slab> met = slabs.stream().filter(s -> achieved.multiply(HUNDRED).compareTo(target.multiply(s.fromPercent())) >= 0)
                    .sorted(Comparator.comparing(Slab::fromPercent)).toList();
            if (!met.isEmpty()) {
                BigDecimal top = met.getLast().reward();
                earned = switch (type) {
                    case FIXED -> top;
                    case PERCENT_ALL -> netSales.multiply(top).divide(HUNDRED);
                    case PERCENT_BAND -> bands(met, target, netSales);
                };
            }
        }
        return earned.setScale(2, RoundingMode.HALF_UP);
    }

    /** Each reached slab pays on the sales from its own start up to the next reached slab's start. */
    private static BigDecimal bands(List<Slab> met, BigDecimal target, BigDecimal netSales) {
        BigDecimal sum = BigDecimal.ZERO;
        for (int i = 0; i < met.size(); i++) {
            BigDecimal start = target.multiply(met.get(i).fromPercent()).divide(HUNDRED);
            BigDecimal end = i + 1 < met.size() ? target.multiply(met.get(i + 1).fromPercent()).divide(HUNDRED) : netSales;
            sum = sum.add(end.subtract(start).multiply(met.get(i).reward()).divide(HUNDRED));
        }
        return sum;
    }
}
