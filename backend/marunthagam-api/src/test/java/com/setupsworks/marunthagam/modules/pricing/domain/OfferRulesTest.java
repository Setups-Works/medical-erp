package com.setupsworks.marunthagam.modules.pricing.domain;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.Arrays;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.pricing.domain.OfferRules.Benefit;
import com.setupsworks.marunthagam.modules.pricing.domain.OfferRules.Kind;
import com.setupsworks.marunthagam.modules.pricing.domain.OfferRules.Line;
import com.setupsworks.marunthagam.modules.pricing.domain.OfferRules.Offer;
import com.setupsworks.marunthagam.modules.pricing.domain.OfferRules.Result;
import com.setupsworks.marunthagam.modules.pricing.domain.OfferRules.State;
import com.setupsworks.marunthagam.modules.pricing.domain.OfferRules.Target;

import org.junit.jupiter.api.Test;

class OfferRulesTest {

    private static final LocalDate DAY = LocalDate.of(2026, 12, 23); // a Wednesday
    private static final UUID SOAP = UUID.randomUUID();
    private static final UUID CREAM = UUID.randomUUID();
    private static final UUID SKIN = UUID.randomUUID();
    private static final UUID MAKER = UUID.randomUUID();

    /** Changes one thing at a time from a plain offer. */
    private static final class Make {
        private final Kind kind;
        private Benefit benefit = Benefit.PERCENT;
        private final String value;
        private int priority = 10;
        private boolean combinable = true;
        private String max;
        private String minBill;
        private Integer minQty;
        private Integer buy;
        private Integer get;
        private Integer near;
        private int weekdays = 127;
        private LocalTime from;
        private LocalTime to;
        private List<Target> targets = List.of();

        Make(Kind kind, String value) {
            this.kind = kind;
            this.value = value;
        }

        Offer offer() {
            return new Offer(UUID.randomUUID(), "Offer", kind, null, priority, combinable, benefit, new BigDecimal(value), num(max), num(minBill), minQty, buy, get, near, DAY.minusDays(1),
                    DAY.plusDays(1), weekdays, from, to, null, null, null, null, null, null, true, targets);
        }

        private static BigDecimal num(String v) {
            return v == null ? null : new BigDecimal(v);
        }
    }

    private static Target item(UUID id, Integer qty) {
        return new Target(id, null, null, qty, false);
    }

    private static Line line(UUID item, String packs, String value) {
        return new Line(item, item == CREAM ? Set.of(SKIN) : Set.of(), item == SOAP ? MAKER : null, new BigDecimal(packs), true, new BigDecimal(value), DAY.plusDays(item == SOAP ? 30 : 400), false);
    }

    private static List<String> off(Result r) {
        return r.lineDiscounts().stream().map(x -> x.setScale(2).toPlainString()).toList();
    }

    private static Result apply(List<Line> lines, Make... offers) {
        return OfferRules.apply(Arrays.stream(offers).map(Make::offer).toList(), lines, DAY);
    }

    @Test
    void aBillOfferIsSharedByValueAndNeedsItsMinimum() {
        List<Line> lines = List.of(line(SOAP, "1", "100"), line(CREAM, "1", "200"));
        Make flat = new Make(Kind.BILL, "50");
        flat.benefit = Benefit.AMOUNT;
        flat.minBill = "300";
        assertThat(off(apply(lines, flat))).containsExactly("16.67", "33.33");
        flat.minBill = "300.01";
        assertThat(apply(lines, flat).used()).isEmpty();
        Make capped = new Make(Kind.BILL, "50");
        capped.max = "30";
        assertThat(off(apply(lines, capped))).containsExactly("10.00", "20.00");
        Make big = new Make(Kind.BILL, "5000");
        big.benefit = Benefit.AMOUNT;
        assertThat(off(apply(lines, big))).containsExactly("100.00", "200.00");
    }

    @Test
    void anItemOfferCoversMedicinesCategoriesAndMakers() {
        List<Line> lines = List.of(line(SOAP, "2", "100"), line(CREAM, "1", "200"));
        Make o = new Make(Kind.ITEM, "10");
        assertThat(off(apply(lines, o))).containsExactly("10.00", "20.00");
        o.targets = List.of(new Target(null, SKIN, null, null, false));
        assertThat(off(apply(lines, o))).containsExactly("0.00", "20.00");
        o.targets = List.of(new Target(null, null, MAKER, null, false));
        assertThat(off(apply(lines, o))).containsExactly("10.00", "0.00");
        o.minQty = 3;
        assertThat(apply(lines, o).used()).isEmpty();
        Make perPack = new Make(Kind.ITEM, "5");
        perPack.benefit = Benefit.AMOUNT;
        perPack.targets = List.of(item(SOAP, null));
        assertThat(off(apply(lines, perPack))).containsExactly("10.00", "0.00");
        Make expiring = new Make(Kind.ITEM, "50");
        expiring.near = 30;
        assertThat(off(apply(lines, expiring))).containsExactly("50.00", "0.00");
        expiring.near = 29;
        assertThat(apply(lines, expiring).used()).isEmpty();
    }

    @Test
    void buyTwoGetOneGivesTheCheapestAndSharesIt() {
        Make o = new Make(Kind.BUY_GET, "100");
        o.buy = 2;
        o.get = 1;
        // Five packs: one set of three, so one free.
        assertThat(off(apply(List.of(line(SOAP, "5", "500")), o))).containsExactly("100.00");
        assertThat(off(apply(List.of(line(SOAP, "6", "600")), o))).containsExactly("200.00");
        assertThat(apply(List.of(line(SOAP, "2", "200")), o).used()).isEmpty();
        // The cheapest pack (10) is free; both lines carry their share.
        assertThat(off(apply(List.of(line(SOAP, "2", "180"), line(CREAM, "1", "10")), o))).containsExactly("9.47", "0.53");
        // Loose units never count as packs.
        Line loose = new Line(SOAP, Set.of(), null, new BigDecimal("3"), false, new BigDecimal("300"), DAY, false);
        assertThat(apply(List.of(loose), o).used()).isEmpty();
    }

    @Test
    void theRewardCanBeAnotherMedicine() {
        Make o = new Make(Kind.BUY_GET, "50");
        o.buy = 2;
        o.get = 1;
        o.targets = List.of(item(SOAP, null), new Target(CREAM, null, null, null, true));
        assertThat(apply(List.of(line(SOAP, "2", "200")), o).used()).isEmpty();
        assertThat(apply(List.of(line(SOAP, "2", "200"), line(CREAM, "1", "100")), o).used().getFirst().discount()).isEqualByComparingTo("50");
        // Two creams but only one earned.
        assertThat(apply(List.of(line(SOAP, "3", "300"), line(CREAM, "2", "200")), o).used().getFirst().discount()).isEqualByComparingTo("50");
    }

    @Test
    void aComboCountsWholeSets() {
        Make o = new Make(Kind.COMBO, "30");
        o.benefit = Benefit.AMOUNT;
        o.targets = List.of(item(SOAP, 2), item(CREAM, 1));
        assertThat(apply(List.of(line(SOAP, "4", "400"), line(CREAM, "3", "300")), o).used().getFirst().discount()).isEqualByComparingTo("60");
        assertThat(apply(List.of(line(SOAP, "1", "100"), line(CREAM, "3", "300")), o).used()).isEmpty();
        o.benefit = Benefit.PERCENT;
        // Two soaps and one cream of the bill: 30% of 300.
        assertThat(apply(List.of(line(SOAP, "3", "300"), line(CREAM, "1", "100")), o).used().getFirst().discount()).isEqualByComparingTo("90");
    }

    @Test
    void priorityDecidesAndAnOfferThatStandsAloneStopsTheRest() {
        List<Line> lines = List.of(line(SOAP, "1", "100"));
        Make first = new Make(Kind.ITEM, "10");
        first.priority = 1;
        Make second = new Make(Kind.BILL, "10");
        second.priority = 2;
        assertThat(off(apply(lines, second, first))).containsExactly("19.00");
        second.combinable = false;
        assertThat(off(apply(lines, second, first))).containsExactly("10.00");
        first.combinable = false;
        second.combinable = true;
        assertThat(off(apply(lines, second, first))).containsExactly("10.00");
        // One that gives nothing blocks nobody.
        first.minBill = "101";
        assertThat(off(apply(lines, second, first))).containsExactly("10.00");
    }

    @Test
    void aTypedDiscountKeepsMedicineOffersAwayButNotBillOffers() {
        Line typed = new Line(SOAP, Set.of(), null, BigDecimal.ONE, true, new BigDecimal("90"), DAY, true);
        assertThat(apply(List.of(typed), new Make(Kind.ITEM, "10")).used()).isEmpty();
        assertThat(off(apply(List.of(typed), new Make(Kind.BILL, "10")))).containsExactly("9.00");
    }

    @Test
    void datesWeekdaysAndHours() {
        Make o = new Make(Kind.BILL, "10");
        LocalDateTime noon = DAY.atTime(12, 0);
        assertThat(OfferRules.runsAt(o.offer(), noon)).isTrue();
        assertThat(OfferRules.runsAt(o.offer(), noon.plusDays(2))).isFalse();
        o.weekdays = 1 << 2; // Wednesday
        assertThat(OfferRules.runsAt(o.offer(), noon)).isTrue();
        assertThat(OfferRules.runsAt(o.offer(), noon.plusDays(1))).isFalse();
        o.from = LocalTime.of(12, 0);
        o.to = LocalTime.of(13, 0);
        assertThat(OfferRules.runsAt(o.offer(), noon)).isTrue();
        assertThat(OfferRules.runsAt(o.offer(), noon.plusHours(1))).isFalse();
        assertThat(OfferRules.state(true, DAY.plusDays(1), null, DAY)).isEqualTo(State.UPCOMING);
        assertThat(OfferRules.state(true, DAY, DAY, DAY)).isEqualTo(State.CURRENT);
        assertThat(OfferRules.state(false, DAY, null, DAY)).isEqualTo(State.OFF);
    }

    @Test
    void aFlashSaleSetsThePriceOfAPackBeforeAnyOtherOffer() {
        Make sale = new Make(Kind.FLASH, "0");
        sale.benefit = Benefit.PRICE;
        sale.from = LocalTime.of(20, 0);
        sale.to = LocalTime.of(8, 0);
        sale.priority = 500;
        sale.targets = List.of(new Target(SOAP, null, null, null, false, new BigDecimal("40")), new Target(CREAM, null, null, null, false, new BigDecimal("900")));
        // It comes first whatever its priority; a price above what the medicine costs changes nothing; half a pack is half the price.
        Result r = apply(List.of(line(SOAP, "2", "100.00"), line(CREAM, "1", "100.00"), line(SOAP, "0.5", "50.00")), new Make(Kind.BILL, "10"), sale);
        assertThat(r.used().getFirst().offer().kind()).isEqualTo(Kind.FLASH);
        assertThat(r.used().getFirst().discount()).isEqualByComparingTo("50");
        assertThat(r.used().get(1).discount()).isEqualByComparingTo("20");
        sale.combinable = false;
        assertThat(apply(List.of(line(SOAP, "2", "100.00")), new Make(Kind.BILL, "10"), sale).used()).hasSize(1);
        // One stretch from 20:00 the day before to 08:00 the day after, not every night.
        Offer o = sale.offer();
        assertThat(OfferRules.runsAt(o, DAY.minusDays(1).atTime(19, 59))).isFalse();
        assertThat(OfferRules.runsAt(o, DAY.atTime(12, 0))).isTrue();
        assertThat(OfferRules.runsAt(o, DAY.plusDays(1).atTime(8, 0))).isFalse();
    }
}
