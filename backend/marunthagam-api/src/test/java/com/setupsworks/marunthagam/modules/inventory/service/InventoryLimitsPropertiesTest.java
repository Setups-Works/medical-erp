package com.setupsworks.marunthagam.modules.inventory.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.List;

import org.junit.jupiter.api.Test;

/** The configured lists are checked when the application starts, so a typo cannot reach a request. */
class InventoryLimitsPropertiesTest {

    @Test
    void windowsAreSortedAndMustBeDistinctWholeNumbers() {
        assertThat(new InventoryLimitsProperties(List.of(90, 30, 60), 100, 366, 30).expiryWindowsDays()).containsExactly(30, 60, 90);
        assertThatThrownBy(() -> new InventoryLimitsProperties(List.of(), 100, 366, 30)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new InventoryLimitsProperties(List.of(30, 30), 100, 366, 30)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new InventoryLimitsProperties(List.of(0, 30), 100, 366, 30)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new InventoryLimitsProperties(List.of(30), 0, 366, 30)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new InventoryLimitsProperties(List.of(30), 1001, 366, 30)).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void movementPeriodLimitsMustBeSensible() {
        assertThatThrownBy(() -> new InventoryLimitsProperties(List.of(30), 100, 0, 1)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new InventoryLimitsProperties(List.of(30), 100, 3661, 30)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new InventoryLimitsProperties(List.of(30), 100, 366, 0)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new InventoryLimitsProperties(List.of(30), 100, 10, 11)).isInstanceOf(IllegalArgumentException.class);
        assertThat(new InventoryLimitsProperties(List.of(30), 100, 366, 366).movementDefaultDays()).isEqualTo(366);
    }
}
