package com.setupsworks.marunthagam.modules.returns.domain;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class ReturnInspectionRulesTest {

    @Test
    void resultParsesAnyCaseAndRejectsUnknownWords() {
        assertThat(ReturnInspectionResult.parse("saleable")).contains(ReturnInspectionResult.SALEABLE);
        assertThat(ReturnInspectionResult.parse(" Damaged ")).contains(ReturnInspectionResult.DAMAGED);
        assertThat(ReturnInspectionResult.parse("EXPIRED")).contains(ReturnInspectionResult.EXPIRED);
        assertThat(ReturnInspectionResult.parse("BROKEN")).isEmpty();
        assertThat(ReturnInspectionResult.parse(null)).isEmpty();
    }

    @Test
    void onlySaleableIsMarkedForRestockAndTheOthersAreNot() {
        assertThat(ReturnInspectionResult.SALEABLE.restockState()).isEqualTo(SalesReturnRules.RestockState.SALEABLE);
        assertThat(ReturnInspectionResult.DAMAGED.restockState())
                .isEqualTo(SalesReturnRules.RestockState.NOT_SALEABLE);
        assertThat(ReturnInspectionResult.EXPIRED.restockState())
                .isEqualTo(SalesReturnRules.RestockState.NOT_SALEABLE);
    }

    @Test
    void worklistFilterParsesAnyCase() {
        assertThat(ReturnInspectionFilter.parse("pending")).contains(ReturnInspectionFilter.PENDING);
        assertThat(ReturnInspectionFilter.parse("All")).contains(ReturnInspectionFilter.ALL);
        assertThat(ReturnInspectionFilter.parse("inspected")).contains(ReturnInspectionFilter.INSPECTED);
        assertThat(ReturnInspectionFilter.parse("DONE")).isEmpty();
        assertThat(ReturnInspectionFilter.parse(null)).isEmpty();
    }
}
