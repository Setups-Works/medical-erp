package com.setupsworks.marunthagam.modules.trade;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.util.stream.Stream;

import org.junit.jupiter.api.Test;

import com.setupsworks.marunthagam.modules.trade.domain.OfferRank;

class OfferRankTest {

    @Test
    void freePacksLowerTheCostOfEachPackReceived() {
        assertThat(OfferRank.unitCost(n("1000"), n("10"), n("1"))).isEqualByComparingTo("90.9091");
        assertThat(OfferRank.unitCost(n("950"), n("10"), n("0"))).isEqualByComparingTo("95");
    }

    @Test
    void onlyWholeSlabsGiveFreePacks() {
        assertThat(OfferRank.freeFor(n("9"), n("10"), n("1"))).isEqualByComparingTo("0");
        assertThat(OfferRank.freeFor(n("25"), n("10"), n("1"))).isEqualByComparingTo("2");
        assertThat(OfferRank.freeFor(n("25"), null, null)).isEqualByComparingTo("0");
        assertThat(OfferRank.freeFor(null, n("10"), n("1"))).isEqualByComparingTo("0");
    }

    @Test
    void theCheapestWithEnoughStockComesFirstAndWhatCantBeOrderedLast() {
        OfferRank noRate = new OfferRank(false, false, null, "A");
        OfferRank cheapButShort = new OfferRank(true, true, n("10"), "B");
        OfferRank dear = new OfferRank(true, false, n("30"), "C");
        OfferRank cheap = new OfferRank(true, false, n("20.0000"), "e");
        OfferRank sameCost = new OfferRank(true, false, n("20"), "D");
        assertThat(Stream.of(noRate, cheapButShort, dear, cheap, sameCost).sorted())
                .containsExactly(sameCost, cheap, dear, cheapButShort, noRate);
    }

    private static BigDecimal n(String v) {
        return new BigDecimal(v);
    }
}
