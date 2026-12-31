package com.setupsworks.marunthagam.modules.pricing.domain;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;
import java.util.regex.Pattern;

/**
 * Rules of the trade schemes (PRC-05 scheme %, PRC-10 value-based, WHS-08 retailer / item overrides), pure so they are
 * unit tested without a database.
 *
 * <p><b>Builder's rules, Prakalya to confirm (Hub #1338):</b>
 * <ul>
 * <li>A scheme applies to a bill when it is active, the bill date is inside its dates and it is for every customer or
 * for this customer.</li>
 * <li><b>Overrides (WHS-08):</b> a retailer-wise scheme replaces the general one, it does not stack on it. The most
 * specific scheme that qualifies wins: retailer + medicine, then retailer, then medicine, then general. Within the
 * same specificity the highest spend threshold reached wins (slabs), then the larger benefit.</li>
 * <li>"Spend" is the line value before scheme discounts and before GST that the caller passes in; a value scheme on a
 * medicine counts only that medicine's lines, one without a medicine counts the whole bill.</li>
 * <li>Free goods of a value scheme are given once per bill, not once per multiple of the threshold.</li>
 * <li>The scheme % of a line and the bill's value % are reported separately; how they combine with the trade and cash
 * discount is the order setting {@code pricing.discount_order} (see GstCalculator).</li>
 * </ul>
 */
public final class TradeSchemeRules {

    /** Same as the columns (numeric(5,2), numeric(18,4) shown at 2 dp) and their CHECKs; the TS schema repeats them. */
    public static final String PCT_PATTERN = "^(0|[1-9][0-9]{0,2})(\\.[0-9]{1,2})?$";
    public static final String PCT_MESSAGE = "Enter a percentage above 0 and up to 100, with up to 2 decimals.";
    public static final String AMOUNT_PATTERN = "^(0|[1-9][0-9]{0,9})(\\.[0-9]{1,2})?$";
    public static final String AMOUNT_MESSAGE = "Enter an amount above 0, with up to 2 decimals.";
    public static final int NAME_MAX = 80;
    public static final int NOTES_MAX = 200;

    private static final Pattern PCT = Pattern.compile(PCT_PATTERN);
    private static final Pattern AMOUNT = Pattern.compile(AMOUNT_PATTERN);
    private static final BigDecimal HUNDRED = new BigDecimal("100");

    private TradeSchemeRules() {
    }

    /** The percentage in the text (above 0, up to 100), or null when it is not valid. */
    public static BigDecimal percent(String text) {
        if (text == null || !PCT.matcher(text.trim()).matches()) {
            return null;
        }
        BigDecimal v = new BigDecimal(text.trim());
        return v.signum() > 0 && v.compareTo(HUNDRED) <= 0 ? v.setScale(2, RoundingMode.UNNECESSARY) : null;
    }

    /** The money amount in the text (above 0), or null when it is not valid. */
    public static BigDecimal amount(String text) {
        if (text == null || !AMOUNT.matcher(text.trim()).matches()) {
            return null;
        }
        BigDecimal v = new BigDecimal(text.trim());
        return v.signum() > 0 ? v.setScale(2, RoundingMode.UNNECESSARY) : null;
    }

    /** What the rules need of a saved scheme. */
    public record Scheme(UUID id, String name, TradeSchemeKind kind, UUID itemId, UUID partyId, BigDecimal minSpend,
            BigDecimal discountPct, UUID freeItemId, BigDecimal freeQty, LocalDate validFrom, LocalDate validTo,
            boolean active) {
    }

    /** One bill line: the medicine and its value before scheme discounts and GST. */
    public record Line(UUID itemId, BigDecimal amount) {
    }

    /** The scheme that applies to the lines at {@link #index}, or null. */
    public record LinePick(int index, Scheme scheme) {
    }

    /** {@code valueDiscount} and {@code freeGoods} are null when no slab is reached; spend is the one they were judged on. */
    public record Outcome(List<LinePick> lines, BigDecimal billSpend, Scheme valueDiscount, BigDecimal valueDiscountSpend,
            Scheme freeGoods, BigDecimal freeGoodsSpend) {
    }

    /** 0 general, 1 medicine, 2 retailer, 3 retailer + medicine. */
    public static int specificity(Scheme s) {
        return (s.partyId() != null ? 2 : 0) + (s.itemId() != null ? 1 : 0);
    }

    /** Active, inside its dates on {@code day}, and for everyone or for this customer. */
    public static boolean eligible(Scheme s, UUID partyId, LocalDate day) {
        return s.active() && !day.isBefore(s.validFrom()) && (s.validTo() == null || !day.isAfter(s.validTo()))
                && (s.partyId() == null || s.partyId().equals(partyId));
    }

    /** Where a scheme stands on {@code today}: shares the free-quantity states. */
    public static SchemeState state(boolean active, LocalDate validFrom, LocalDate validTo, LocalDate today) {
        return FreeQtyRules.state(active, validFrom, validTo, today);
    }

    /** What the scheme's threshold is judged on: its medicine's lines, or the whole bill. */
    public static BigDecimal spendFor(Scheme s, List<Line> lines) {
        BigDecimal sum = BigDecimal.ZERO;
        for (Line l : lines) {
            if (s.itemId() == null || s.itemId().equals(l.itemId())) {
                sum = sum.add(l.amount());
            }
        }
        return sum;
    }

    public static Outcome evaluate(List<Scheme> schemes, UUID partyId, LocalDate day, List<Line> lines) {
        List<Scheme> usable = schemes.stream().filter(s -> eligible(s, partyId, day)).toList();
        List<LinePick> picks = new ArrayList<>();
        for (int i = 0; i < lines.size(); i++) {
            UUID item = lines.get(i).itemId();
            Scheme best = usable.stream().filter(s -> s.kind() == TradeSchemeKind.ITEM_PERCENT && item.equals(s.itemId()))
                    .max(PRECEDENCE).orElse(null);
            picks.add(new LinePick(i, best));
        }
        BigDecimal billSpend = lines.stream().map(Line::amount).reduce(BigDecimal.ZERO, BigDecimal::add);
        Scheme value = bestReached(usable, TradeSchemeKind.VALUE_PERCENT, lines);
        Scheme free = bestReached(usable, TradeSchemeKind.VALUE_FREE_GOODS, lines);
        return new Outcome(picks, billSpend, value, value == null ? null : spendFor(value, lines), free,
                free == null ? null : spendFor(free, lines));
    }

    private static Scheme bestReached(List<Scheme> usable, TradeSchemeKind kind, List<Line> lines) {
        return usable.stream().filter(s -> s.kind() == kind && spendFor(s, lines).compareTo(s.minSpend()) >= 0)
                .max(PRECEDENCE).orElse(null);
    }

    /** Most specific first, then the highest threshold reached, then the larger benefit. */
    private static final Comparator<Scheme> PRECEDENCE = Comparator.comparingInt(TradeSchemeRules::specificity)
            .thenComparing(s -> s.minSpend() == null ? BigDecimal.ZERO : s.minSpend())
            .thenComparing(s -> s.discountPct() != null ? s.discountPct()
                    : s.freeQty() == null ? BigDecimal.ZERO : s.freeQty());
}
