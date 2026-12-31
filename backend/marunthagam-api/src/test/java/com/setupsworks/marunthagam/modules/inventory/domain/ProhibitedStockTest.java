package com.setupsworks.marunthagam.modules.inventory.domain;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.inventory.api.ProhibitedStock;
import com.setupsworks.marunthagam.modules.inventory.api.ProhibitedStock.Entry;

import org.junit.jupiter.api.Test;

/** What an entry of the banned and recalled list covers (CAT-12). */
class ProhibitedStockTest {

    private final UUID item = UUID.randomUUID();

    @Test
    void aWholeMedicineEntryCoversEveryBatchAndABatchEntryOnlyItsOwn() {
        Entry ban = new Entry(item, "Test Syrup", null, "BANNED", "TEST 1");
        Entry recall = new Entry(item, "Test Syrup", "RB-7", "RECALLED", "TEST 2");
        assertThat(ban.covers(item, "ANY")).isTrue();
        assertThat(ban.covers(item, null)).isTrue();
        assertThat(ban.covers(UUID.randomUUID(), "ANY")).isFalse();
        assertThat(recall.covers(item, " rb-7 ")).isTrue();
        assertThat(recall.covers(item, "RB-8")).isFalse();
        assertThat(recall.covers(item, null)).isFalse();
        assertThat(ProhibitedStock.covering(List.of(recall, ban), item, "RB-8")).contains(ban);
        assertThat(ProhibitedStock.covering(List.of(recall), item, "RB-8")).isEmpty();
    }

    @Test
    void theReasonNamesTheNotice() {
        assertThat(new Entry(item, "Test Syrup", null, "BANNED", "TEST 1").reason()).isEqualTo("is banned (notice TEST 1)");
        assertThat(new Entry(item, "Test Syrup", "RB-7", "RECALLED", "TEST 2").reason()).isEqualTo("batch RB-7 is recalled (notice TEST 2)");
    }
}
