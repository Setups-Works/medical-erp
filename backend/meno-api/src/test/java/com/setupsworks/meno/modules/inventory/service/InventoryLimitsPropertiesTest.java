package com.setupsworks.meno.modules.inventory.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.List;

import org.junit.jupiter.api.Test;

/** The configured lists are checked when the application starts, so a typo cannot reach a request. */
class InventoryLimitsPropertiesTest {

    @Test
    void windowsAreSortedAndMustBeDistinctWholeNumbers() {
        assertThat(new InventoryLimitsProperties(List.of(90, 30, 60), 100).expiryWindowsDays()).containsExactly(30, 60, 90);
        assertThatThrownBy(() -> new InventoryLimitsProperties(List.of(), 100)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new InventoryLimitsProperties(List.of(30, 30), 100)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new InventoryLimitsProperties(List.of(0, 30), 100)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new InventoryLimitsProperties(List.of(30), 0)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new InventoryLimitsProperties(List.of(30), 1001)).isInstanceOf(IllegalArgumentException.class);
    }
}
