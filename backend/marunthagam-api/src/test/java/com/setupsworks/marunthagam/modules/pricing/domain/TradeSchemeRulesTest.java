package com.setupsworks.marunthagam.modules.pricing.domain;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.pricing.domain.TradeSchemeRules.Line;
import com.setupsworks.marunthagam.modules.pricing.domain.TradeSchemeRules.Outcome;
import com.setupsworks.marunthagam.modules.pricing.domain.TradeSchemeRules.Scheme;

import org.junit.jupiter.api.Test;

/** Trade-scheme rules (PRC-05, PRC-10, WHS-08): field patterns, eligibility, overrides, slabs and free goods. */
class TradeSchemeRulesTest {

    private static final LocalDate DAY = LocalDate.of(2026, 12, 18);
    private static final UUID PARA = UUID.randomUUID();
    private static final UUID AMOX = UUID.randomUUID();
    private static final UUID RETAILER = UUID.randomUUID();
    private static final UUID OTHER = UUID.randomUUID();

    private static BigDecimal d(String v) {
        return new BigDecimal(v);
    }

    private static Scheme item(String name, UUID item, UUID party, String pct) {
        return new Scheme(UUID.randomUUID(), name, TradeSchemeKind.ITEM_PERCENT, item, party, null, d(pct), null, null,
                DAY.minusDays(1), null, true);
    }

    private static Scheme value(String name, UUID item, UUID party, String min, String pct) {
        return new Scheme(UUID.randomUUID(), name, TradeSchemeKind.VALUE_PERCENT, item, party, d(min), d(pct), null,
                null, DAY.minusDays(1), null, true);
    }

    private static Scheme free(String name, UUID item, UUID party, String min, UUID freeItem, String qty) {
        return new Scheme(UUID.randomUUID(), name, TradeSchemeKind.VALUE_FREE_GOODS, item, party, d(min), null,
                freeItem, d(qty), DAY.minusDays(1), null, true);
    }

    @Test
    void percentAndAmountPatterns() {
        assertThat(TradeSchemeRules.percent("5")).isEqualByComparingTo("5.00");
        assertThat(TradeSchemeRules.percent("12.5")).isEqualByComparingTo("12.50");
        assertThat(TradeSchemeRules.percent("100")).isEqualByComparingTo("100.00");
        for (String bad : new String[] { "0", "0.00", "100.01", "101", "-1", "1.234", "abc", "", " ", null, "1e2" }) {
            assertThat(TradeSchemeRules.percent(bad)).as("percent %s", bad).isNull();
        }
        assertThat(TradeSchemeRules.amount("5000")).isEqualByComparingTo("5000.00");
        assertThat(TradeSchemeRules.amount("0.01")).isEqualByComparingTo("0.01");
        for (String bad : new String[] { "0", "0.00", "-5", "1.234", "12345678901", "abc", "", null }) {
            assertThat(TradeSchemeRules.amount(bad)).as("amount %s", bad).isNull();
        }
    }

    @Test
    void eligibilityNeedsActiveDatesAndCustomer() {
        Scheme general = item("g", PARA, null, "5");
        assertThat(TradeSchemeRules.eligible(general, null, DAY)).isTrue();
        assertThat(TradeSchemeRules.eligible(general, RETAILER, DAY)).isTrue();
        Scheme forRetailer = item("r", PARA, RETAILER, "8");
        assertThat(TradeSchemeRules.eligible(forRetailer, RETAILER, DAY)).isTrue();
        assertThat(TradeSchemeRules.eligible(forRetailer, OTHER, DAY)).isFalse();
        assertThat(TradeSchemeRules.eligible(forRetailer, null, DAY)).isFalse();
        Scheme off = new Scheme(UUID.randomUUID(), "o", TradeSchemeKind.ITEM_PERCENT, PARA, null, null, d("5"), null,
                null, DAY, null, false);
        assertThat(TradeSchemeRules.eligible(off, null, DAY)).isFalse();
        Scheme window = new Scheme(UUID.randomUUID(), "w", TradeSchemeKind.ITEM_PERCENT, PARA, null, null, d("5"),
                null, null, DAY, DAY.plusDays(2), true);
        assertThat(TradeSchemeRules.eligible(window, null, DAY.minusDays(1))).isFalse();
        assertThat(TradeSchemeRules.eligible(window, null, DAY)).isTrue();
        assertThat(TradeSchemeRules.eligible(window, null, DAY.plusDays(2))).isTrue();
        assertThat(TradeSchemeRules.eligible(window, null, DAY.plusDays(3))).isFalse();
    }

    @Test
    void retailerSchemeOverridesTheGeneralOneInsteadOfStacking() {
        Scheme general = item("general", PARA, null, "5");
        Scheme retailer = item("retailer", PARA, RETAILER, "3"); // lower, but it replaces the general one
        List<Line> lines = List.of(new Line(PARA, d("1000")), new Line(AMOX, d("500")));
        Outcome forRetailer = TradeSchemeRules.evaluate(List.of(general, retailer), RETAILER, DAY, lines);
        assertThat(forRetailer.lines().get(0).scheme()).isSameAs(retailer);
        assertThat(forRetailer.lines().get(1).scheme()).isNull(); // no scheme on the other medicine
        Outcome forOther = TradeSchemeRules.evaluate(List.of(general, retailer), OTHER, DAY, lines);
        assertThat(forOther.lines().get(0).scheme()).isSameAs(general);
        assertThat(TradeSchemeRules.evaluate(List.of(general, retailer), null, DAY, lines).lines().get(0).scheme())
                .isSameAs(general);
    }

    @Test
    void valueSchemeHighestSlabReachedWins() {
        Scheme s5 = value("5k", null, null, "5000", "2");
        Scheme s10 = value("10k", null, null, "10000", "4");
        Scheme s20 = value("20k", null, null, "20000", "6");
        List<Scheme> all = List.of(s5, s10, s20);
        assertThat(TradeSchemeRules.evaluate(all, null, DAY, List.of(new Line(PARA, d("4999.99")))).valueDiscount())
                .isNull();
        assertThat(TradeSchemeRules.evaluate(all, null, DAY, List.of(new Line(PARA, d("5000")))).valueDiscount())
                .isSameAs(s5);
        Outcome mixed = TradeSchemeRules.evaluate(all, null, DAY,
                List.of(new Line(PARA, d("7000")), new Line(AMOX, d("3500"))));
        assertThat(mixed.valueDiscount()).isSameAs(s10);
        assertThat(mixed.valueDiscountSpend()).isEqualByComparingTo("10500");
        assertThat(mixed.billSpend()).isEqualByComparingTo("10500");
        assertThat(TradeSchemeRules.evaluate(all, null, DAY, List.of(new Line(PARA, d("99999")))).valueDiscount())
                .isSameAs(s20);
    }

    @Test
    void valueSchemeOnAMedicineCountsOnlyThatMedicine() {
        Scheme onPara = value("para 3k", PARA, null, "3000", "5");
        List<Line> lines = List.of(new Line(PARA, d("2000")), new Line(AMOX, d("5000")), new Line(PARA, d("1000")));
        Outcome out = TradeSchemeRules.evaluate(List.of(onPara), null, DAY, lines);
        assertThat(out.valueDiscount()).isSameAs(onPara);
        assertThat(out.valueDiscountSpend()).isEqualByComparingTo("3000"); // the two PARA lines, not the bill's 8000
        Outcome short_ = TradeSchemeRules.evaluate(List.of(onPara), null, DAY, List.of(new Line(PARA, d("2999")),
                new Line(AMOX, d("9000"))));
        assertThat(short_.valueDiscount()).isNull();
    }

    @Test
    void retailerValueSchemeShadowsTheGeneralSlabItQualifiesFor() {
        Scheme general = value("general 10k", null, null, "10000", "6");
        Scheme retailer = value("retailer 5k", null, RETAILER, "5000", "4");
        List<Line> lines = List.of(new Line(PARA, d("12000")));
        assertThat(TradeSchemeRules.evaluate(List.of(general, retailer), RETAILER, DAY, lines).valueDiscount())
                .isSameAs(retailer);
        assertThat(TradeSchemeRules.evaluate(List.of(general, retailer), OTHER, DAY, lines).valueDiscount())
                .isSameAs(general);
        // A retailer slab that is not reached does not block the general one.
        Scheme retailerHigh = value("retailer 50k", null, RETAILER, "50000", "9");
        assertThat(TradeSchemeRules.evaluate(List.of(general, retailerHigh), RETAILER, DAY, lines).valueDiscount())
                .isSameAs(general);
    }

    @Test
    void freeGoodsAreGivenOncePerBillAndSeparateFromThePercentage() {
        Scheme pct = value("pct", null, null, "5000", "3");
        Scheme gift = free("gift", null, null, "5000", AMOX, "2");
        Outcome out = TradeSchemeRules.evaluate(List.of(pct, gift), null, DAY, List.of(new Line(PARA, d("25000"))));
        assertThat(out.valueDiscount()).isSameAs(pct);
        assertThat(out.freeGoods()).isSameAs(gift); // 25000 is five times 5000, still one gift
        assertThat(out.freeGoods().freeQty()).isEqualByComparingTo("2");
        assertThat(TradeSchemeRules.evaluate(List.of(gift), null, DAY, List.of(new Line(PARA, d("100")))).freeGoods())
                .isNull();
    }

    @Test
    void stateFollowsTheFreeQuantityStates() {
        assertThat(TradeSchemeRules.state(true, DAY.minusDays(1), null, DAY)).isEqualTo(SchemeState.CURRENT);
        assertThat(TradeSchemeRules.state(true, DAY.plusDays(1), null, DAY)).isEqualTo(SchemeState.UPCOMING);
        assertThat(TradeSchemeRules.state(true, DAY.minusDays(5), DAY.minusDays(1), DAY)).isEqualTo(SchemeState.ENDED);
        assertThat(TradeSchemeRules.state(false, DAY.minusDays(5), null, DAY)).isEqualTo(SchemeState.OFF);
    }
}
