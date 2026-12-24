package com.setupsworks.marunthagam.modules.sales.domain;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;

import com.setupsworks.marunthagam.common.gst.GstCalculator.PriceMode;

import org.junit.jupiter.api.Test;

/** PRC-15: what an offer takes off a line comes back to the paisa, between the item discount and the bill discount. */
class PosMathsOfferTest {

    private static PosMaths.Priced price(String rate, String qty, String item, String bill, String offer) {
        return PosMaths.price(new PosMaths.Line(n(rate), n(rate), null, n(qty), null, n(item), n(bill), n("12"), BigDecimal.ZERO).withOffer(n(offer)), PriceMode.MRP_INCLUSIVE, true);
    }

    private static BigDecimal n(String v) {
        return new BigDecimal(v);
    }

    @Test
    void theOfferIsTakenExactly() {
        PosMaths.Priced p = price("112", "3", "0", "0", "112");
        assertThat(p.total()).isEqualByComparingTo("224");
        assertThat(p.offerDiscount()).isEqualByComparingTo("112");
        assertThat(p.taxable()).isEqualByComparingTo("200");
        assertThat(price("33.33", "7", "0", "0", "17.77").total().setScale(2, java.math.RoundingMode.HALF_UP)).isEqualByComparingTo("215.54");
    }

    @Test
    void theBillDiscountIsOnWhatTheOfferLeft() {
        PosMaths.Priced p = price("100", "2", "10", "10", "80");
        assertThat(p.itemDiscount()).isEqualByComparingTo("20");
        assertThat(p.offerDiscount()).isEqualByComparingTo("80");
        assertThat(p.billDiscount()).isEqualByComparingTo("10");
        assertThat(p.total()).isEqualByComparingTo("90");
    }

    @Test
    void aFullyFreeLineIsZero() {
        assertThat(price("112", "1", "0", "5", "112").total()).isEqualByComparingTo("0");
    }
}
