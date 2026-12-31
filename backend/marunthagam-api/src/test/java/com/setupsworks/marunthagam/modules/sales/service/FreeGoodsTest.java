package com.setupsworks.marunthagam.modules.sales.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.sales.dto.response.SalesInvoiceLineResponse;

import org.junit.jupiter.api.Test;

/** Free goods are read on the line they came with; a given line of another batch stays its own. Made-up names. */
class FreeGoodsTest {

    private static final UUID ITEM = UUID.randomUUID();

    private static SalesInvoiceLineResponse line(int no, String batch, String qty, String pct, String discount) {
        return new SalesInvoiceLineResponse(UUID.randomUUID(), no, ITEM, "SAMPLE INFUSION", batch, LocalDate.of(2027, 12, 31), qty, "0.0000", "41.0800",
                "39.1238", pct, discount, "5.0000", "0.0000", "0.0000", "0.0000", "0.0000", "0.0000", "3004");
    }

    @Test
    void freeUnitsJoinTheLineTheyCameWith() {
        var read = FreeGoods.onTheirLines(List.of(line(1, "B1", "20.0000", "0.0000", "0.0000"), line(2, "B1", "2.0000", "100.0000", "78.2476")));
        assertThat(read.lines()).singleElement().satisfies(l -> {
            assertThat(l.qty()).isEqualTo("20.0000");
            assertThat(l.freeQty()).isEqualTo("2.0000");
        });
        assertThat(read.worth()).isEqualByComparingTo(new BigDecimal("78.2476"));
    }

    @Test
    void aGivenLineOfAnotherBatchStaysItsOwn() {
        var read = FreeGoods.onTheirLines(List.of(line(1, "B1", "5", "0", "0"), line(2, "B2", "1", "100", "10")));
        assertThat(read.lines()).hasSize(2);
        assertThat(read.worth()).isZero();
    }
}
