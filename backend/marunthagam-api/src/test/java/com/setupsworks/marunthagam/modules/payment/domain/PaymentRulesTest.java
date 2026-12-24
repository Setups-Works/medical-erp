package com.setupsworks.marunthagam.modules.payment.domain;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDate;
import java.util.List;

import org.junit.jupiter.api.Test;

/** The pure rules of a supplier payment. Synthetic values only. */
class PaymentRulesTest {

    @Test
    void moneyIsExactTextWithUpTo4DecimalsAndAboveZero() {
        assertThat(PaymentRules.positiveMoney("0.1")).hasValue(new java.math.BigDecimal("0.1000"));
        assertThat(PaymentRules.positiveMoney("1250.5050").orElseThrow().toPlainString()).isEqualTo("1250.5050");
        assertThat(PaymentRules.positiveMoney("0.0001")).isPresent();
        assertThat(PaymentRules.positiveMoney("0")).isEmpty();
        assertThat(PaymentRules.positiveMoney("0.0000")).isEmpty();
        assertThat(PaymentRules.positiveMoney("-1")).isEmpty();
        assertThat(PaymentRules.positiveMoney("1.23456")).isEmpty();
        assertThat(PaymentRules.positiveMoney("1e3")).isEmpty();
        assertThat(PaymentRules.positiveMoney("1,000")).isEmpty();
        assertThat(PaymentRules.positiveMoney(" 1")).isEmpty();
        assertThat(PaymentRules.positiveMoney(null)).isEmpty();
        assertThat(PaymentRules.positiveMoney("123456789012345")).isEmpty(); // 15 digits do not fit numeric(18,4)
    }

    @Test
    void aSumOfTwoDecimalsIsExact() {
        var a = PaymentRules.positiveMoney("0.1").orElseThrow();
        var b = PaymentRules.positiveMoney("0.2").orElseThrow();
        assertThat(a.add(b)).isEqualByComparingTo("0.3").isEqualTo(new java.math.BigDecimal("0.3000"));
    }

    @Test
    void aChequeDatedAfterThePaymentIsPostDated() {
        LocalDate day = LocalDate.of(2026, 12, 1);
        assertThat(PaymentRules.isPdc(day.plusDays(1), day)).isTrue();
        assertThat(PaymentRules.isPdc(day, day)).isFalse();
        assertThat(PaymentRules.isPdc(day.minusDays(1), day)).isFalse();
        assertThat(PaymentRules.isPdc(null, day)).isFalse();
    }

    @Test
    void textIsTidiedAndControlCharactersAreFound() {
        assertThat(PaymentRules.tidy("  UTR   123 ")).isEqualTo("UTR 123");
        assertThat(PaymentRules.tidy("   ")).isNull();
        assertThat(PaymentRules.tidy(null)).isNull();
        assertThat(PaymentRules.hasControl("a\tb")).isTrue();
        assertThat(PaymentRules.hasControl("ab")).isFalse();
    }

    @Test
    void theRequestHashChangesWithAnyPart() {
        String one = PaymentRules.requestHash(List.of("a", "b"));
        assertThat(one).hasSize(64).isEqualTo(PaymentRules.requestHash(List.of("a", "b")));
        assertThat(PaymentRules.requestHash(List.of("a", "c"))).isNotEqualTo(one);
        assertThat(PaymentRules.requestHash(List.of("ab", ""))).isNotEqualTo(PaymentRules.requestHash(List.of("a", "b")));
    }
}
