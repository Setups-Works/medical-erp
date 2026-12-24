package com.setupsworks.marunthagam.modules.sales.domain;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;

/** Which same-salt medicine to offer first (POS-24) and which lower-price one a line can switch to (POS-23). Pure. */
public final class CounterChoices {

    private static final int SCALE = 6;

    private CounterChoices() {
    }

    /** {@code expiry} null: no stock. {@code marginPct} null: the cost isn't recorded. */
    public record Candidate<T>(T of, LocalDate expiry, BigDecimal marginPct) {
    }

    /**
     * In stock first, then by the weighted sum of how early it expires and how good its margin is, each compared with the
     * other candidates (the earliest expiry and the best margin count in full, the latest and the lowest not at all).
     */
    public static <T> List<T> rank(List<Candidate<T>> all, int expiryWeight, int marginWeight) {
        List<Candidate<T>> stocked = all.stream().filter(c -> c.expiry() != null).toList();
        LocalDate first = stocked.stream().map(Candidate::expiry).min(Comparator.naturalOrder()).orElse(null);
        LocalDate last = stocked.stream().map(Candidate::expiry).max(Comparator.naturalOrder()).orElse(null);
        List<BigDecimal> margins = stocked.stream().map(Candidate::marginPct).filter(m -> m != null).sorted().toList();
        return all.stream().sorted(Comparator.comparing((Candidate<T> c) -> c.expiry() == null)
                .thenComparing(c -> c.expiry() == null ? BigDecimal.ZERO
                        : share(BigDecimal.valueOf(ChronoUnit.DAYS.between(c.expiry(), last)),
                                BigDecimal.valueOf(ChronoUnit.DAYS.between(first, last)))
                                .multiply(BigDecimal.valueOf(expiryWeight))
                                .add(c.marginPct() == null ? BigDecimal.ZERO
                                        : share(c.marginPct().subtract(margins.getFirst()),
                                                margins.getLast().subtract(margins.getFirst()))
                                                .multiply(BigDecimal.valueOf(marginWeight))),
                        Comparator.reverseOrder()))
                .map(Candidate::of).toList();
    }

    private static BigDecimal share(BigDecimal part, BigDecimal whole) {
        return whole.signum() == 0 ? BigDecimal.ZERO : part.divide(whole, SCALE, RoundingMode.HALF_UP);
    }

    /** A pack as the counter sells it: its price, how many units it holds (null: not recorded) and what the batch holds. */
    public record Pack(BigDecimal rate, BigDecimal units, BigDecimal onHand) {
    }

    /** {@code qty} packs or {@code looseQty} units of the other medicine, and what the customer saves before discounts. */
    public record Switch(BigDecimal qty, BigDecimal looseQty, BigDecimal saving) {
    }

    /**
     * The same number of units of {@code to} instead of {@code from}; empty when it isn't cheaper, the batch holds too
     * little, the pack sizes can't be compared or the units don't fit its packs and it can't be sold loose.
     */
    public static Optional<Switch> convert(Pack from, BigDecimal qty, BigDecimal looseQty, Pack to, boolean looseAllowed) {
        boolean sized = from.units() != null && from.units().signum() > 0 && to.units() != null && to.units().signum() > 0;
        if (!sized && (from.units() != null || to.units() != null)) {
            return Optional.empty();
        }
        BigDecimal fromSize = sized ? from.units() : BigDecimal.ONE;
        BigDecimal toSize = sized ? to.units() : BigDecimal.ONE;
        BigDecimal units = looseQty != null ? looseQty : qty.multiply(fromSize);
        BigDecimal cost = from.rate().multiply(units).divide(fromSize, SCALE, RoundingMode.HALF_UP);
        BigDecimal next = to.rate().multiply(units).divide(toSize, SCALE, RoundingMode.HALF_UP);
        BigDecimal saving = cost.subtract(next).setScale(2, RoundingMode.HALF_UP);
        BigDecimal packs = units.divide(toSize, 4, RoundingMode.HALF_UP);
        if (saving.signum() <= 0 || packs.compareTo(to.onHand()) > 0) {
            return Optional.empty();
        }
        if (units.remainder(toSize).signum() == 0) {
            return Optional.of(new Switch(units.divide(toSize, 0, RoundingMode.UNNECESSARY), null, saving));
        }
        boolean whole = units.stripTrailingZeros().scale() <= 0;
        return looseAllowed && whole && toSize.compareTo(BigDecimal.ONE) > 0
                ? Optional.of(new Switch(null, units, saving)) : Optional.empty();
    }
}
