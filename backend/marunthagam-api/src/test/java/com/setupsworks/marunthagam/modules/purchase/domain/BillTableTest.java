package com.setupsworks.marunthagam.modules.purchase.domain;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;

class BillTableTest {

    private static BillTable.Text text(String s, float x, float y) {
        return new BillTable.Text(s, x, y, s.length() * 5f);
    }

    @Test
    void itemsOnALineBecomeCellsReadLeftToRight() {
        var rows = BillTable.rows(List.of(text("Qty", 100, 10), text("Item", 10, 11), text("code", 32, 10),
                text("A1", 10, 30), text(" ", 50, 30)));
        assertThat(rows).containsExactly(List.of("Item code", "Qty"), List.of("A1"));
    }

    @Test
    void theHeadingRowNeedsThreeBillWordsAndShortRowsAreLeftOut() {
        var table = BillTable.table(List.of(List.of("Test Distributors"), List.of("Code", "Batch", "Qty", "Rate"),
                List.of("A1", "B1", "10", "5"), List.of("Total", "50")));
        assertThat(table).containsExactly(List.of("Code", "Batch", "Qty", "Rate"), List.of("A1", "B1", "10", "5"));
        assertThat(BillTable.table(List.of(List.of("Hello", "World")))).isEmpty();
        assertThat(BillTable.map(table, Map.of("batchNo", "Batch", "mrp", "Missing")))
                .containsExactly(Map.of("batchNo", "B1", "mrp", ""));
    }

    @Test
    void expiryAndBillDatesAreReadOnlyWhenTheyAreClear() {
        assertThat(BillTable.expiry("3/27")).isEqualTo("03/2027");
        assertThat(BillTable.expiry("12-2028")).isEqualTo("12/2028");
        assertThat(BillTable.expiry("soon")).isEqualTo("soon");
        assertThat(BillTable.billDate("05/04/2026")).isEqualTo(LocalDate.of(2026, 4, 5));
        assertThat(BillTable.billDate("2026-04-05")).isEqualTo(LocalDate.of(2026, 4, 5));
        assertThat(BillTable.billDate("31/02/2026")).isNull();
        assertThat(BillTable.billDate(null)).isNull();
    }
}
