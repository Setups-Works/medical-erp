package com.setupsworks.marunthagam.modules.purchase.domain;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.util.List;

import com.setupsworks.marunthagam.modules.purchase.domain.LandedCost.Basis;

import org.junit.jupiter.api.Test;

class LandedCostTest {

    private static Basis basis(String taxable, String units) {
        return new Basis(new BigDecimal(taxable), new BigDecimal(units));
    }

    private static BigDecimal sum(List<BigDecimal> v) {
        return v.stream().reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    @Test
    void sharesInProportionToTaxableValue() {
        var shares = LandedCost.allocate(new BigDecimal("100.00"), List.of(basis("300", "10"), basis("100", "10")));
        assertThat(shares.get(0)).isEqualByComparingTo("75.0000");
        assertThat(shares.get(1)).isEqualByComparingTo("25.0000");
    }

    @Test
    void sharesAlwaysAddUpToTheCharges() {
        var shares = LandedCost.allocate(new BigDecimal("10.00"),
                List.of(basis("1", "1"), basis("1", "1"), basis("1", "1")));
        assertThat(sum(shares)).isEqualByComparingTo("10.00");
        assertThat(shares.get(0)).isEqualByComparingTo("3.34");
        assertThat(shares.get(1)).isEqualByComparingTo("3.33");
    }

    @Test
    void freeOnlyInvoiceSharesByUnits() {
        var shares = LandedCost.allocate(new BigDecimal("30.00"), List.of(basis("0", "10"), basis("0", "20")));
        assertThat(shares.get(0)).isEqualByComparingTo("10.0000");
        assertThat(shares.get(1)).isEqualByComparingTo("20.0000");
    }

    @Test
    void noChargesMeansNoShare() {
        var shares = LandedCost.allocate(BigDecimal.ZERO, List.of(basis("50", "5"), basis("70", "7")));
        assertThat(sum(shares)).isEqualByComparingTo("0");
    }
}
