package com.setupsworks.marunthagam.modules.pricing.domain;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.stream.IntStream;

import com.setupsworks.marunthagam.modules.pricing.api.Allocation;

/**
 * What offers take off a bill (PRC-15). Pure. Offers go in order of priority (1 first), each on what the earlier ones left. An offer that can't be
 * combined is used alone: it applies only when nothing applied before it, and nothing applies after it. A percentage or an amount is worked out on the
 * lines it covers and shared between them in proportion, so a return gives back what was really paid.
 */
public final class OfferRules {

    private static final BigDecimal HUNDRED = BigDecimal.valueOf(100);

    private OfferRules() {
    }

    public enum Kind { BILL, ITEM, BUY_GET, COMBO, FLASH }

    public enum Benefit { PERCENT, AMOUNT, PRICE }

    public enum State { OFF, UPCOMING, CURRENT, ENDED }

    /** Exactly one id. {@code qty} only in a combo; {@code price} a pack only in a flash sale; {@code reward}: what a BUY_GET gives. */
    public record Target(UUID itemId, UUID categoryId, UUID manufacturerId, Integer qty, boolean reward, BigDecimal price) {

        public Target(UUID itemId, UUID categoryId, UUID manufacturerId, Integer qty, boolean reward) {
            this(itemId, categoryId, manufacturerId, qty, reward, null);
        }
    }

    public record Offer(UUID id, String name, Kind kind, UUID branchId, int priority, boolean combinable, Benefit benefit, BigDecimal value,
            BigDecimal maxDiscount, BigDecimal minBill, Integer minQty, Integer buyQty, Integer getQty, Integer nearExpiryDays, LocalDate validFrom,
            LocalDate validTo, int weekdays, LocalTime fromTime, LocalTime toTime, UUID segmentId, Integer spendDays, BigDecimal spendMin,
            String couponCode, Integer maxUses, Integer maxUsesPerCustomer, boolean active, List<Target> targets) {
    }

    /** {@code groups}: the medicine's category and the category above it. */
    public record Line(UUID itemId, Set<UUID> groups, UUID manufacturerId, BigDecimal packs, boolean wholePacks, BigDecimal value, LocalDate expiryDate,
            boolean typedDiscount) {
    }

    public record Used(Offer offer, BigDecimal discount) {
    }

    public record Result(List<BigDecimal> lineDiscounts, List<Used> used) {
    }

    public static State state(boolean active, LocalDate from, LocalDate to, LocalDate day) {
        if (!active) {
            return State.OFF;
        }
        return day.isBefore(from) ? State.UPCOMING : to != null && day.isAfter(to) ? State.ENDED : State.CURRENT;
    }

    /** A flash sale is one stretch of time, from its first day and time to its last; anything else follows its dates. */
    public static State state(Offer o, LocalDateTime at) {
        if (o.kind() != Kind.FLASH || !o.active()) {
            return state(o.active(), o.validFrom(), o.validTo(), at.toLocalDate());
        }
        return at.isBefore(o.validFrom().atTime(o.fromTime())) ? State.UPCOMING : at.isBefore(o.validTo().atTime(o.toTime())) ? State.CURRENT : State.ENDED;
    }

    /** The date, the weekday and the hours; the end time is not part of the offer. */
    public static boolean runsAt(Offer o, LocalDateTime at) {
        if (o.kind() == Kind.FLASH) {
            return state(o, at) == State.CURRENT;
        }
        LocalTime time = at.toLocalTime();
        return state(o.active(), o.validFrom(), o.validTo(), at.toLocalDate()) == State.CURRENT
                && (o.weekdays() >> (at.getDayOfWeek().getValue() - 1) & 1) == 1
                && (o.fromTime() == null || !time.isBefore(o.fromTime()) && time.isBefore(o.toTime()));
    }

    /** The offers given are already allowed for this customer, branch and moment. */
    public static Result apply(Collection<Offer> offers, List<Line> lines, LocalDate day) {
        BigDecimal[] left = lines.stream().map(l -> l.value().setScale(2, RoundingMode.DOWN)).toArray(BigDecimal[]::new);
        BigDecimal[] off = IntStream.range(0, left.length).mapToObj(i -> BigDecimal.ZERO).toArray(BigDecimal[]::new);
        BigDecimal billValue = sum(List.of(left));
        List<Used> used = new ArrayList<>();
        for (Offer o : offers.stream().sorted(Comparator.comparing((Offer o) -> o.kind() != Kind.FLASH).thenComparingInt(Offer::priority).thenComparing(Offer::id)).toList()) {
            if (!used.isEmpty() && !o.combinable() || o.minBill() != null && billValue.compareTo(o.minBill()) < 0) {
                continue;
            }
            if (o.kind() == Kind.FLASH) {
                BigDecimal given = flash(o, lines, left, off);
                if (given.signum() > 0) {
                    used.add(new Used(o, given));
                    if (!o.combinable()) {
                        break;
                    }
                }
                continue;
            }
            List<Integer> covered = new ArrayList<>();
            BigDecimal discount = discount(o, lines, left, covered, day);
            if (o.maxDiscount() != null) {
                discount = discount.min(o.maxDiscount());
            }
            List<BigDecimal> weights = covered.stream().map(i -> left[i]).toList();
            discount = discount.min(sum(weights)).setScale(2, RoundingMode.HALF_UP);
            if (discount.signum() <= 0) {
                continue;
            }
            List<BigDecimal> shares = Allocation.largestRemainder(discount, weights, Allocation.TieBreak.EARLIER_LINE);
            for (int n = 0; n < shares.size(); n++) {
                int i = covered.get(n);
                left[i] = left[i].subtract(shares.get(n));
                off[i] = off[i].add(shares.get(n));
            }
            used.add(new Used(o, discount));
            if (!o.combinable()) {
                break;
            }
        }
        return new Result(List.of(off), used);
    }

    /** Each medicine at its flash price a pack (a loose unit at its share). A price above what it costs anyway changes nothing. */
    private static BigDecimal flash(Offer o, List<Line> lines, BigDecimal[] left, BigDecimal[] off) {
        BigDecimal given = BigDecimal.ZERO;
        for (int i = 0; i < left.length; i++) {
            Line l = lines.get(i);
            Target t = l.typedDiscount() ? null : o.targets().stream().filter(x -> l.itemId().equals(x.itemId())).findFirst().orElse(null);
            BigDecimal cut = t == null ? BigDecimal.ZERO : left[i].subtract(t.price().multiply(l.packs()).setScale(2, RoundingMode.HALF_UP));
            if (cut.signum() > 0) {
                left[i] = left[i].subtract(cut);
                off[i] = off[i].add(cut);
                given = given.add(cut);
            }
        }
        return given;
    }

    private static BigDecimal discount(Offer o, List<Line> lines, BigDecimal[] left, List<Integer> covered, LocalDate day) {
        return switch (o.kind()) {
            case BILL -> {
                covered.addAll(IntStream.range(0, lines.size()).boxed().toList());
                yield o.benefit() == Benefit.AMOUNT ? o.value() : percent(sum(List.of(left)), o.value());
            }
            case ITEM -> {
                BigDecimal packs = BigDecimal.ZERO;
                for (int i = 0; i < lines.size(); i++) {
                    if (qualifies(o, lines.get(i), false, day)) {
                        covered.add(i);
                        packs = packs.add(lines.get(i).packs());
                    }
                }
                if (covered.isEmpty() || o.minQty() != null && packs.compareTo(BigDecimal.valueOf(o.minQty())) < 0) {
                    yield BigDecimal.ZERO;
                }
                yield o.benefit() == Benefit.AMOUNT ? o.value().multiply(packs) : percent(sum(covered.stream().map(i -> left[i]).toList()), o.value());
            }
            case BUY_GET -> buyGet(o, lines, left, covered, day);
            case COMBO -> combo(o, lines, left, covered);
            case FLASH -> BigDecimal.ZERO; // priced line by line in flash()
        };
    }

    private static BigDecimal buyGet(Offer o, List<Line> lines, BigDecimal[] left, List<Integer> covered, LocalDate day) {
        boolean other = o.targets().stream().anyMatch(Target::reward);
        List<Integer> rewards = new ArrayList<>();
        List<Integer> bought = new ArrayList<>();
        for (int i = 0; i < lines.size(); i++) {
            if (other && qualifies(o, lines.get(i), true, day) && wholeUnits(lines.get(i)) > 0) {
                rewards.add(i);
            } else if (qualifies(o, lines.get(i), false, day) && wholeUnits(lines.get(i)) > 0) {
                bought.add(i);
            }
        }
        long units = bought.stream().mapToLong(i -> wholeUnits(lines.get(i))).sum();
        long free = other ? units / o.buyQty() * o.getQty() : units / (o.buyQty() + o.getQty()) * o.getQty();
        if (!other) {
            rewards = bought;
        }
        BigDecimal value = cheapest(rewards, lines, left, free);
        covered.addAll(bought);
        if (other) {
            covered.addAll(rewards);
        }
        return percent(value, o.value());
    }

    /** The value of the {@code units} cheapest packs of these lines. */
    private static BigDecimal cheapest(List<Integer> of, List<Line> lines, BigDecimal[] left, long units) {
        BigDecimal value = BigDecimal.ZERO;
        long wanted = units;
        for (int i : of.stream().sorted(Comparator.<Integer, BigDecimal>comparing(i -> each(lines.get(i), left[i])).thenComparing(Comparator.naturalOrder())).toList()) {
            long take = Math.min(wanted, wholeUnits(lines.get(i)));
            value = value.add(each(lines.get(i), left[i]).multiply(BigDecimal.valueOf(take)));
            wanted -= take;
        }
        return value;
    }

    private static BigDecimal combo(Offer o, List<Line> lines, BigDecimal[] left, List<Integer> covered) {
        long sets = Long.MAX_VALUE;
        for (Target t : o.targets()) {
            sets = Math.min(sets, comboLines(t, lines).stream().mapToLong(i -> wholeUnits(lines.get(i))).sum() / t.qty());
        }
        if (o.targets().isEmpty() || sets == 0) {
            return BigDecimal.ZERO;
        }
        BigDecimal value = BigDecimal.ZERO;
        for (Target t : o.targets()) {
            List<Integer> of = comboLines(t, lines);
            covered.addAll(of);
            value = value.add(cheapest(of, lines, left, sets * t.qty()));
        }
        return o.benefit() == Benefit.AMOUNT ? o.value().multiply(BigDecimal.valueOf(sets)) : percent(value, o.value());
    }

    private static List<Integer> comboLines(Target t, List<Line> lines) {
        return IntStream.range(0, lines.size()).filter(i -> lines.get(i).itemId().equals(t.itemId()) && !lines.get(i).typedDiscount() && wholeUnits(lines.get(i)) > 0)
                .boxed().toList();
    }

    private static boolean qualifies(Offer o, Line l, boolean reward, LocalDate day) {
        if (l.typedDiscount() || o.nearExpiryDays() != null && !reward && (l.expiryDate() == null || l.expiryDate().isAfter(day.plusDays(o.nearExpiryDays())))) {
            return false;
        }
        List<Target> targets = o.targets().stream().filter(t -> t.reward() == reward).toList();
        return targets.isEmpty() ? !reward : targets.stream().anyMatch(t -> l.itemId().equals(t.itemId())
                || t.categoryId() != null && l.groups().contains(t.categoryId())
                || t.manufacturerId() != null && t.manufacturerId().equals(l.manufacturerId()));
    }

    private static long wholeUnits(Line l) {
        return l.wholePacks() ? l.packs().longValue() : 0;
    }

    private static BigDecimal each(Line l, BigDecimal left) {
        return left.divide(l.packs(), 10, RoundingMode.HALF_UP);
    }

    private static BigDecimal percent(BigDecimal of, BigDecimal pct) {
        return of.multiply(pct).divide(HUNDRED, 10, RoundingMode.HALF_UP);
    }

    private static BigDecimal sum(List<BigDecimal> values) {
        return values.stream().reduce(BigDecimal.ZERO, BigDecimal::add);
    }
}
