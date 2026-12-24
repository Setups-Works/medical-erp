package com.setupsworks.marunthagam.modules.sales.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

import com.setupsworks.marunthagam.common.error.MarunthagamException;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/** The quantity / money rules and the status machine of a sales order, with no Spring and no database. */
class SalesOrderRulesTest {

    @Test
    void amountIsQtyTimesRateLessTheDiscountAtFourDecimalsHalfUp() {
        assertThat(SalesOrderRules.amount(new BigDecimal("10.000"), new BigDecimal("12.5000"), new BigDecimal("0.00")))
                .isEqualByComparingTo("125.0000");
        assertThat(SalesOrderRules.amount(new BigDecimal("10.000"), new BigDecimal("12.5000"), new BigDecimal("10.00")))
                .isEqualByComparingTo("112.5000");
        // 2.5 x 3.3333 x 99.99 / 100 = 8.332416675: rounds to 4 decimals.
        assertThat(SalesOrderRules.amount(new BigDecimal("2.500"), new BigDecimal("3.3333"), new BigDecimal("0.01")))
                .isEqualTo(new BigDecimal("8.3324"));
        // A full discount is a free line, not an error.
        assertThat(SalesOrderRules.amount(new BigDecimal("5"), new BigDecimal("9.9999"), new BigDecimal("100.00")))
                .isEqualByComparingTo("0");
        assertThat(SalesOrderRules.amount(new BigDecimal("3"), new BigDecimal("0.0001"), new BigDecimal("0")).scale())
                .isEqualTo(4);
    }

    @Test
    void subtotalSumsTheStoredAmountsNotRoundedDisplays() {
        assertThat(SalesOrderRules.subtotal(List.of(new BigDecimal("0.3333"), new BigDecimal("0.3333"),
                new BigDecimal("0.3333")))).isEqualTo(new BigDecimal("0.9999"));
        assertThat(SalesOrderRules.subtotal(List.of())).isEqualTo(new BigDecimal("0.0000"));
    }

    @ParameterizedTest
    @ValueSource(strings = { "0", "0.00", "5", "12.5", "99.99", "100", "100.0", "100.00" })
    void goodDiscounts(String text) {
        assertThat(SalesOrderRules.discount(text, "lines[0].discountPct")).isEqualByComparingTo(text);
        assertThat(SalesOrderRules.discount(text, "x").scale()).isEqualTo(2);
    }

    @ParameterizedTest
    @ValueSource(strings = { "-1", "100.01", "101", "5.555", "abc", "1,5", "1e1" })
    void badDiscountsNameTheField(String text) {
        assertThatThrownBy(() -> SalesOrderRules.discount(text, "lines[2].discountPct")).isInstanceOfSatisfying(
                MarunthagamException.class, e -> {
                    assertThat(e.code()).isEqualTo("SALES_ORDER_DISCOUNT_INVALID");
                    assertThat(e.status().value()).isEqualTo(400);
                    assertThat(e.properties()).containsEntry("field", "lines[2].discountPct");
                });
    }

    @Test
    void anEmptyDiscountOrFreeQuantityMeansNone() {
        assertThat(SalesOrderRules.discount(null, "x")).isEqualByComparingTo("0");
        assertThat(SalesOrderRules.discount(" ", "x")).isEqualByComparingTo("0");
        assertThat(SalesOrderRules.freeQty(null, "x")).isEqualByComparingTo("0");
        assertThat(SalesOrderRules.freeQty("", "x").scale()).isEqualTo(3);
    }

    @ParameterizedTest
    @ValueSource(strings = { "0", "1", "99999.999", "2.5" })
    void goodFreeQuantitiesIncludingZero(String text) {
        assertThat(SalesOrderRules.freeQty(text, "lines[0].freeQty")).isEqualByComparingTo(text);
    }

    @ParameterizedTest
    @ValueSource(strings = { "-1", "100000", "1.0001", "abc" })
    void badFreeQuantities(String text) {
        assertThatThrownBy(() -> SalesOrderRules.freeQty(text, "lines[1].freeQty")).isInstanceOfSatisfying(
                MarunthagamException.class, e -> assertThat(e.code()).isEqualTo("SALES_ORDER_FREE_QTY_INVALID"));
    }

    @ParameterizedTest
    @ValueSource(strings = { "0", "0.000", "-1", "1.0001", "100000", "abc", "", "01" })
    void badQuantities(String text) {
        assertThatThrownBy(() -> SalesOrderRules.qty(text, "lines[3].qty")).isInstanceOfSatisfying(MarunthagamException.class,
                e -> assertThat(e.code()).isEqualTo("SALES_ORDER_QTY_INVALID"));
    }

    @ParameterizedTest
    @ValueSource(strings = { "-0.5", "1.23456", "1000000", "abc", "" })
    void badRates(String text) {
        assertThatThrownBy(() -> SalesOrderRules.rate(text, "lines[1].rate")).isInstanceOfSatisfying(MarunthagamException.class,
                e -> assertThat(e.code()).isEqualTo("SALES_ORDER_RATE_INVALID"));
    }

    @Test
    void expectedDateMayBeTodayOrLaterButNotBefore() {
        LocalDate today = LocalDate.of(2026, 12, 20);
        SalesOrderRules.checkExpectedDate(null, today);
        SalesOrderRules.checkExpectedDate(today, today);
        SalesOrderRules.checkExpectedDate(today.plusDays(3), today);
        assertThatThrownBy(() -> SalesOrderRules.checkExpectedDate(today.minusDays(1), today)).isInstanceOfSatisfying(
                MarunthagamException.class, e -> assertThat(e.code()).isEqualTo("SALES_ORDER_EXPECTED_DATE_INVALID"));
    }

    @Test
    void statusMachineOnlyMovesForward() {
        assertThat(SalesOrderStatus.DRAFT.canConfirm()).isTrue();
        assertThat(SalesOrderStatus.CONFIRMED.canConfirm()).isFalse();
        assertThat(SalesOrderStatus.CANCELLED.canConfirm()).isFalse();
        assertThat(SalesOrderStatus.DRAFT.canCancel()).isTrue();
        assertThat(SalesOrderStatus.CONFIRMED.canCancel()).isTrue();
        assertThat(SalesOrderStatus.CANCELLED.canCancel()).isFalse();
        // The dashboard counts in this order.
        assertThat(SalesOrderStatus.values()).containsExactly(SalesOrderStatus.DRAFT, SalesOrderStatus.CONFIRMED,
                SalesOrderStatus.CANCELLED);
    }

    @Test
    void cleanTrimsAndDropsBlankNotes() {
        assertThat(SalesOrderRules.clean("  hello ")).isEqualTo("hello");
        assertThat(SalesOrderRules.clean("   ")).isNull();
        assertThat(SalesOrderRules.clean(null)).isNull();
    }
}
