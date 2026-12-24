package com.setupsworks.marunthagam.modules.inventory.domain;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.util.List;

import org.junit.jupiter.api.Test;

class JournalCostingTest {

    @Test
    void theCostTakenIsSharedByMrpValue() {
        var costs = JournalCosting.unitCosts(new BigDecimal("90"), List.of(
                new JournalCosting.Output(new BigDecimal("10"), new BigDecimal("12")),
                new JournalCosting.Output(new BigDecimal("5"), new BigDecimal("12"))));
        assertThat(costs).allSatisfy(c -> assertThat(c).isEqualByComparingTo("6"));
    }
}
