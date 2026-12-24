package com.setupsworks.marunthagam.modules.compliance.domain;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;

import com.setupsworks.marunthagam.modules.compliance.domain.CeilingRules.Check;
import com.setupsworks.marunthagam.modules.compliance.domain.CeilingRules.Result;

import org.junit.jupiter.api.Test;

/** The ceiling price check in BigDecimal (CMP-12): MRP without GST at 4 decimals half-up, OVER / WITHIN / NO_RATE. */
class CeilingRulesTest {

    private static BigDecimal d(String v) {
        return new BigDecimal(v);
    }

    @Test
    void mrpAboveTheCeilingWithoutGstIsOver() {
        // 112 / 1.12 = 100 exactly; ceiling 90 -> 10 over.
        Check c = CeilingRules.check(d("112.0000"), d("12.0000"), d("90.0000"));
        assertThat(c.result()).isEqualTo(Result.OVER);
        assertThat(c.mrpExGst()).isEqualByComparingTo("100.0000").hasScaleOf(4);
        assertThat(c.excess()).isEqualByComparingTo("10.0000").hasScaleOf(4);
    }

    @Test
    void mrpEqualToTheCeilingIsWithin() {
        Check c = CeilingRules.check(d("112"), d("12"), d("100"));
        assertThat(c.result()).isEqualTo(Result.WITHIN);
        assertThat(c.excess()).isEqualByComparingTo("0").hasScaleOf(4);
    }

    @Test
    void roundingIsHalfUpAtFourDecimals() {
        // 10 / 1.05 = 9.52380952... -> 9.5238; 1 / 1.18 = 0.84745762... -> 0.8475 (half-up at the 4th decimal).
        assertThat(CeilingRules.check(d("10"), d("5"), d("20")).mrpExGst()).isEqualByComparingTo("9.5238");
        assertThat(CeilingRules.check(d("1"), d("18"), d("20")).mrpExGst()).isEqualByComparingTo("0.8475");
        // 0.0001 / 1 = exact; 0.00005 style half: 1.00005 / 1 -> 1.0001 (HALF_UP), not 1.0000 (HALF_EVEN).
        assertThat(CeilingRules.check(d("1.00005"), d("0"), d("20")).mrpExGst()).isEqualByComparingTo("1.0001");
    }

    @Test
    void zeroRateKeepsTheMrp() {
        Check c = CeilingRules.check(d("25.5"), d("0"), d("25.0"));
        assertThat(c.mrpExGst()).isEqualByComparingTo("25.5000");
        assertThat(c.result()).isEqualTo(Result.OVER);
        assertThat(c.excess()).isEqualByComparingTo("0.5000");
    }

    @Test
    void noRateIsNeverGuessed() {
        Check c = CeilingRules.check(d("500"), null, d("1"));
        assertThat(c.result()).isEqualTo(Result.NO_RATE);
        assertThat(c.mrpExGst()).isNull();
        assertThat(c.excess()).isNull();
    }

    @Test
    void ceilingIsComparedAtFourDecimals() {
        // 9.5238 against a ceiling of 9.52384 (rounds to 9.5238): not over.
        assertThat(CeilingRules.check(d("10"), d("5"), d("9.52384")).result()).isEqualTo(Result.WITHIN);
    }

    @Test
    void tidyCollapsesSpacesAndBlankBecomesNull() {
        assertThat(CeilingRules.tidy("  S.O.  1234 (E)  ")).isEqualTo("S.O. 1234 (E)");
        assertThat(CeilingRules.tidy("   ")).isNull();
        assertThat(CeilingRules.tidy(null)).isNull();
    }
}
