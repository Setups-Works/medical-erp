package com.setupsworks.marunthagam.modules.inventory.domain;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.util.UUID;

import org.junit.jupiter.api.Test;

class LocationStockRulesTest {

    @Test
    void quantityIsPositiveWithUpToFourDecimals() {
        assertThat(LocationStockRules.parseQty("12")).contains(new BigDecimal("12.0000"));
        assertThat(LocationStockRules.parseQty("0.0001")).contains(new BigDecimal("0.0001"));
        assertThat(LocationStockRules.parseQty("99999999999999.9999")).isPresent();
        for (String bad : new String[] { null, "", "0", "0.0000", "-1", "+1", "1.23456", "1,5", "abc", " 1", "100000000000000" }) {
            assertThat(LocationStockRules.parseQty(bad)).as(String.valueOf(bad)).isEmpty();
        }
    }

    @Test
    void twoNullsAreTheSameLocation() {
        UUID a = UUID.randomUUID();
        assertThat(LocationStockRules.sameLocation(null, null)).isTrue();
        assertThat(LocationStockRules.sameLocation(a, a)).isTrue();
        assertThat(LocationStockRules.sameLocation(a, null)).isFalse();
        assertThat(LocationStockRules.sameLocation(null, a)).isFalse();
        assertThat(LocationStockRules.sameLocation(a, UUID.randomUUID())).isFalse();
    }

    @Test
    void aLocationCanBeEmptiedButNeverOverdrawn() {
        assertThat(LocationStockRules.remainingAfter(new BigDecimal("3"), new BigDecimal("3"))).contains(BigDecimal.ZERO);
        assertThat(LocationStockRules.remainingAfter(new BigDecimal("3"), new BigDecimal("3.0001"))).isEmpty();
    }

    @Test
    void theRequestHashSeparatesDifferentMoves() {
        UUID b = UUID.randomUUID();
        UUID w = UUID.randomUUID();
        String h = LocationStockRules.requestHash(b, null, w, new BigDecimal("2.0000"), null);
        assertThat(h).hasSize(64).isEqualTo(LocationStockRules.requestHash(b, null, w, new BigDecimal("2.0000"), null));
        assertThat(h).isNotEqualTo(LocationStockRules.requestHash(b, null, w, new BigDecimal("3.0000"), null));
        assertThat(h).isNotEqualTo(LocationStockRules.requestHash(b, w, null, new BigDecimal("2.0000"), null));
    }

    @Test
    void notesAreTidied() {
        assertThat(LocationStockRules.tidy("  to   cold   room ")).isEqualTo("to cold room");
    }
}
