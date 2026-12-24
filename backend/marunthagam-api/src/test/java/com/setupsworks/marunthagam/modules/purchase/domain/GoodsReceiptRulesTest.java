package com.setupsworks.marunthagam.modules.purchase.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;

import com.setupsworks.marunthagam.common.error.MarunthagamException;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/** The quantity, batch and date rules and the status machine of a goods received note, no Spring, no database. */
class GoodsReceiptRulesTest {

    private static final LocalDate TODAY = LocalDate.of(2026, 12, 4);

    private static BigDecimal d(String v) {
        return new BigDecimal(v);
    }

    private static GoodsReceiptRules.Quantities q(String received, String free, String shortQty, String excess,
            String damaged) {
        return new GoodsReceiptRules.Quantities(d(received), d(free), d(shortQty), d(excess), d(damaged));
    }

    private static void assertCode(Runnable call, String code) {
        assertThatThrownBy(call::run).isInstanceOfSatisfying(MarunthagamException.class,
                e -> assertThat(e.code()).isEqualTo(code));
    }

    @ParameterizedTest
    @ValueSource(strings = { "0", "0.000", "1", "0.001", "99999.999", "10.5" })
    void goodQuantitiesIncludingZero(String text) {
        assertThat(GoodsReceiptRules.qty(text, "lines[0].receivedQty")).isEqualByComparingTo(text);
        assertThat(GoodsReceiptRules.qty(text, "lines[0].receivedQty").scale()).isEqualTo(3);
    }

    @ParameterizedTest
    @ValueSource(strings = { "-1", "1.0001", "100000", "abc", "", "1,5", " 1", "01", "1e3" })
    void badQuantitiesNameTheField(String text) {
        assertThatThrownBy(() -> GoodsReceiptRules.qty(text, "lines[2].damagedQty")).isInstanceOfSatisfying(
                MarunthagamException.class, e -> {
                    assertThat(e.code()).isEqualTo("PURCHASE_GRN_QTY_INVALID");
                    assertThat(e.properties()).containsEntry("field", "lines[2].damagedQty");
                });
    }

    @Test
    void nullQuantityIsRejected() {
        assertCode(() -> GoodsReceiptRules.qty(null, "x"), "PURCHASE_GRN_QTY_INVALID");
    }

    @ParameterizedTest
    @ValueSource(strings = { "0.0001", "1", "125.5", "999999.9999" })
    void goodMrp(String text) {
        assertThat(GoodsReceiptRules.mrp(text, "lines[0].mrp")).isEqualByComparingTo(text);
        assertThat(GoodsReceiptRules.mrp(text, "lines[0].mrp").scale()).isEqualTo(4);
    }

    @ParameterizedTest
    @ValueSource(strings = { "0", "0.0000", "-1", "1.00001", "1000000", "abc", "" })
    void badMrp(String text) {
        assertCode(() -> GoodsReceiptRules.mrp(text, "lines[0].mrp"), "PURCHASE_GRN_MRP_INVALID");
    }

    @Test
    void batchNumberIsTrimmedAndBoundedTo30() {
        assertThat(GoodsReceiptRules.batchNo("  B-101 ", "f")).isEqualTo("B-101");
        assertThat(GoodsReceiptRules.batchNo("x".repeat(30), "f")).hasSize(30);
        for (String bad : new String[] { null, "", "   ", "x".repeat(31) }) {
            assertCode(() -> GoodsReceiptRules.batchNo(bad, "lines[0].batchNo"), "PURCHASE_GRN_BATCH_INVALID");
        }
    }

    @Test
    void somethingMustHaveArrived() {
        assertThatCode(() -> GoodsReceiptRules.checkQuantities(q("10", "0", "0", "0", "0"), "lines[0]"))
                .doesNotThrowAnyException();
        assertThatCode(() -> GoodsReceiptRules.checkQuantities(q("0", "5", "0", "0", "0"), "lines[0]"))
                .doesNotThrowAnyException(); // only free goods arrived
        assertCode(() -> GoodsReceiptRules.checkQuantities(q("0", "0", "0", "0", "0"), "lines[0]"),
                "PURCHASE_GRN_NOTHING_RECEIVED");
        // Only short recorded and nothing received is still "nothing arrived".
        assertCode(() -> GoodsReceiptRules.checkQuantities(q("0", "0", "5", "0", "0"), "lines[0]"),
                "PURCHASE_GRN_NOTHING_RECEIVED");
    }

    @Test
    void damagedIsPartOfReceivedAndNeverMoreThanIt() {
        assertThatCode(() -> GoodsReceiptRules.checkQuantities(q("10", "0", "0", "0", "10"), "lines[0]"))
                .doesNotThrowAnyException();
        assertThatThrownBy(() -> GoodsReceiptRules.checkQuantities(q("10", "0", "0", "0", "10.001"), "lines[3]"))
                .isInstanceOfSatisfying(MarunthagamException.class, e -> {
                    assertThat(e.code()).isEqualTo("PURCHASE_GRN_DAMAGED_EXCEEDS_RECEIVED");
                    assertThat(e.properties()).containsEntry("field", "lines[3].damagedQty");
                });
        assertCode(() -> GoodsReceiptRules.checkQuantities(q("0", "0", "0", "0", "1"), "lines[0]"),
                "PURCHASE_GRN_DAMAGED_EXCEEDS_RECEIVED");
    }

    @Test
    void aLineIsShortOrExcessNeverBoth() {
        assertThatCode(() -> GoodsReceiptRules.checkQuantities(q("10", "0", "2", "0", "0"), "lines[0]"))
                .doesNotThrowAnyException();
        assertThatCode(() -> GoodsReceiptRules.checkQuantities(q("10", "0", "0", "3", "0"), "lines[0]"))
                .doesNotThrowAnyException();
        assertCode(() -> GoodsReceiptRules.checkQuantities(q("10", "0", "2", "3", "0"), "lines[0]"),
                "PURCHASE_GRN_SHORT_AND_EXCESS");
    }

    @Test
    void expiryMustBeAfterManufacturingAndManufacturingNotInTheFuture() {
        assertThatCode(() -> GoodsReceiptRules.checkDates(null, TODAY.plusYears(2), TODAY, "lines[0]"))
                .doesNotThrowAnyException();
        assertThatCode(() -> GoodsReceiptRules.checkDates(TODAY.minusMonths(1), TODAY.plusYears(2), TODAY, "lines[0]"))
                .doesNotThrowAnyException();
        assertThatCode(() -> GoodsReceiptRules.checkDates(TODAY, TODAY.plusDays(1), TODAY, "lines[0]"))
                .doesNotThrowAnyException();
        assertThatThrownBy(() -> GoodsReceiptRules.checkDates(TODAY.minusDays(5), TODAY.minusDays(5), TODAY, "lines[1]"))
                .isInstanceOfSatisfying(MarunthagamException.class, e -> {
                    assertThat(e.code()).isEqualTo("PURCHASE_GRN_EXPIRY_BEFORE_MFG");
                    assertThat(e.properties()).containsEntry("field", "lines[1].expiryDate");
                });
        assertCode(() -> GoodsReceiptRules.checkDates(TODAY.plusDays(1), TODAY.plusYears(2), TODAY, "lines[0]"),
                "PURCHASE_GRN_MFG_IN_FUTURE");
    }

    @Test
    void challanDateIsNotAfterToday() {
        GoodsReceiptRules.checkChallanDate(null, TODAY);
        GoodsReceiptRules.checkChallanDate(TODAY, TODAY);
        assertCode(() -> GoodsReceiptRules.checkChallanDate(TODAY.plusDays(1), TODAY),
                "PURCHASE_GRN_CHALLAN_DATE_INVALID");
    }

    @Test
    void aBatchIsExpiredOnlyAfterItsExpiryDay() {
        assertThat(GoodsReceiptRules.expiredAt(TODAY.minusDays(1), TODAY)).isTrue();
        assertThat(GoodsReceiptRules.expiredAt(TODAY, TODAY)).isFalse();
        assertThat(GoodsReceiptRules.expiredAt(TODAY.plusDays(1), TODAY)).isFalse();
    }

    @Test
    void lineKeyIgnoresCaseAndEdgeSpaces() {
        UUID item = UUID.randomUUID();
        assertThat(GoodsReceiptRules.lineKey(item, " ab-1 ", TODAY)).isEqualTo(GoodsReceiptRules.lineKey(item, "AB-1", TODAY));
        assertThat(GoodsReceiptRules.lineKey(item, "AB-1", TODAY))
                .isNotEqualTo(GoodsReceiptRules.lineKey(item, "AB-1", TODAY.plusDays(1)));
    }

    @Test
    void cleanTrimsAndDropsBlank() {
        assertThat(GoodsReceiptRules.clean("  hi ")).isEqualTo("hi");
        assertThat(GoodsReceiptRules.clean("   ")).isNull();
        assertThat(GoodsReceiptRules.clean(null)).isNull();
    }

    @Test
    void onlyADraftCanBeCancelled() {
        assertThat(GoodsReceiptStatus.DRAFT.canCancel()).isTrue();
        assertThat(GoodsReceiptStatus.CANCELLED.canCancel()).isFalse();
    }
}
