package com.setupsworks.marunthagam.modules.purchase.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

import com.setupsworks.marunthagam.common.error.MarunthagamException;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/** The quantity / money rules and the status machine of a purchase order, with no Spring and no database. */
class PurchaseOrderRulesTest {

    @Test
    void amountIsQtyTimesRateAtFourDecimalsHalfUp() {
        assertThat(PurchaseOrderRules.amount(new BigDecimal("10.000"), new BigDecimal("12.5000")))
                .isEqualByComparingTo("125.0000");
        // 2.5 x 3.3333 = 8.33325: the 5th decimal rounds up, not down (CALCULATIONS.md section 3).
        assertThat(PurchaseOrderRules.amount(new BigDecimal("2.500"), new BigDecimal("3.3333")))
                .isEqualTo(new BigDecimal("8.3333"));
        assertThat(PurchaseOrderRules.amount(new BigDecimal("0.001"), new BigDecimal("0.0005")))
                .isEqualTo(new BigDecimal("0.0000"));
        assertThat(PurchaseOrderRules.amount(new BigDecimal("3"), new BigDecimal("0.00005")).scale()).isEqualTo(4);
    }

    @Test
    void subtotalSumsTheStoredAmountsNotRoundedDisplays() {
        BigDecimal sum = PurchaseOrderRules.subtotal(List.of(new BigDecimal("0.3333"), new BigDecimal("0.3333"),
                new BigDecimal("0.3333")));
        assertThat(sum).isEqualTo(new BigDecimal("0.9999"));
        assertThat(PurchaseOrderRules.subtotal(List.of())).isEqualTo(new BigDecimal("0.0000"));
    }

    @ParameterizedTest
    @ValueSource(strings = { "1", "0.001", "99999.999", "10.5", "0.5" })
    void goodQuantities(String text) {
        assertThat(PurchaseOrderRules.qty(text, "lines[0].qty")).isEqualByComparingTo(text);
        assertThat(PurchaseOrderRules.qty(text, "lines[0].qty").scale()).isEqualTo(3);
    }

    @ParameterizedTest
    @ValueSource(strings = { "0", "0.000", "-1", "1.0001", "100000", "abc", "", "1,5", " 1", "01", "1e3", "999999" })
    void badQuantitiesAreRejectedWithTheFieldNamed(String text) {
        assertThatThrownBy(() -> PurchaseOrderRules.qty(text, "lines[3].qty")).isInstanceOfSatisfying(
                MarunthagamException.class, e -> {
                    assertThat(e.code()).isEqualTo("PURCHASE_ORDER_QTY_INVALID");
                    assertThat(e.status().value()).isEqualTo(400);
                    assertThat(e.properties()).containsEntry("field", "lines[3].qty");
                });
        assertThatThrownBy(() -> PurchaseOrderRules.qty(null, "x")).isInstanceOf(MarunthagamException.class);
    }

    @ParameterizedTest
    @ValueSource(strings = { "0", "0.0000", "98.5", "999999.9999", "1", "12.3456" })
    void goodRatesIncludingZero(String text) {
        assertThat(PurchaseOrderRules.rate(text, "lines[0].rate")).isEqualByComparingTo(text);
        assertThat(PurchaseOrderRules.rate(text, "lines[0].rate").scale()).isEqualTo(4);
    }

    @ParameterizedTest
    @ValueSource(strings = { "-0.5", "1.23456", "1000000", "abc", "", "1,5", "00.5", "1e3" })
    void badRates(String text) {
        assertThatThrownBy(() -> PurchaseOrderRules.rate(text, "lines[1].rate")).isInstanceOfSatisfying(
                MarunthagamException.class, e -> {
                    assertThat(e.code()).isEqualTo("PURCHASE_ORDER_RATE_INVALID");
                    assertThat(e.properties()).containsEntry("field", "lines[1].rate");
                });
    }

    @Test
    void biggestLineAndTwoHundredOfThemStillFitTheColumn() {
        // numeric(18,4) holds under 10^14: 200 lines of 99999.999 x 999999.9999 is about 2 x 10^13.
        BigDecimal biggest = PurchaseOrderRules.amount(new BigDecimal("99999.999"), new BigDecimal("999999.9999"));
        assertThat(biggest.multiply(BigDecimal.valueOf(200))).isLessThan(new BigDecimal("100000000000000"));
    }

    @Test
    void expectedDateMayBeTheOrderDateOrLaterButNotEarlier() {
        LocalDate today = LocalDate.of(2026, 12, 3);
        assertThatCode(() -> PurchaseOrderRules.checkExpectedDate(null, today)).doesNotThrowAnyException();
        assertThatCode(() -> PurchaseOrderRules.checkExpectedDate(today, today)).doesNotThrowAnyException();
        assertThatCode(() -> PurchaseOrderRules.checkExpectedDate(today.plusDays(10), today)).doesNotThrowAnyException();
        assertThatThrownBy(() -> PurchaseOrderRules.checkExpectedDate(today.minusDays(1), today))
                .isInstanceOfSatisfying(MarunthagamException.class,
                        e -> assertThat(e.code()).isEqualTo("PURCHASE_ORDER_EXPECTED_DATE_INVALID"));
    }

    @Test
    void cleanTrimsAndTurnsBlankIntoNull() {
        assertThat(PurchaseOrderRules.clean("  Deliver in the morning  ")).isEqualTo("Deliver in the morning");
        assertThat(PurchaseOrderRules.clean("   ")).isNull();
        assertThat(PurchaseOrderRules.clean(null)).isNull();
    }

    @Test
    void statusMachineAllowsOnlyTheAgreedTransitions() {
        assertThat(PurchaseOrderStatus.DRAFT.canEdit()).isTrue();
        assertThat(PurchaseOrderStatus.ISSUED.canEdit()).isFalse();
        assertThat(PurchaseOrderStatus.CANCELLED.canEdit()).isFalse();
        assertThat(PurchaseOrderStatus.DRAFT.canIssue()).isTrue();
        assertThat(PurchaseOrderStatus.ISSUED.canIssue()).isFalse();
        assertThat(PurchaseOrderStatus.CANCELLED.canIssue()).isFalse();
        assertThat(PurchaseOrderStatus.DRAFT.canCancel()).isTrue();
        assertThat(PurchaseOrderStatus.ISSUED.canCancel()).isTrue();
        assertThat(PurchaseOrderStatus.CANCELLED.canCancel()).isFalse();
    }
}
