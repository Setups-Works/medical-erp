package com.setupsworks.marunthagam.modules.catalog.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;

/** The approval threshold, the job number format and the guards on the configuration. */
class BulkUpdatePropertiesTest {

    private static BulkUpdateProperties props(int threshold) {
        return new BulkUpdateProperties(threshold, 5000, 500, 20, "BU", 6);
    }

    @Test
    void approvalIsRequiredOnlyAboveTheThreshold() {
        BulkUpdateProperties p = props(50);
        assertThat(p.approvalRequired(1)).isFalse();
        assertThat(p.approvalRequired(50)).isFalse();
        assertThat(p.approvalRequired(51)).isTrue();
        assertThat(props(0).approvalRequired(1)).isTrue();
    }

    @Test
    void jobNumbersArePaddedWithThePrefix() {
        assertThat(props(50).jobNumber(12)).isEqualTo("BU-000012");
        assertThat(new BulkUpdateProperties(50, 5000, 500, 20, "MB", 3).jobNumber(7)).isEqualTo("MB-007");
        assertThat(props(50).jobNumber(1234567)).isEqualTo("BU-1234567");
    }

    @Test
    void badConfigurationIsRefusedAtStartUp() {
        assertThatThrownBy(() -> new BulkUpdateProperties(-1, 5000, 500, 20, "BU", 6))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new BulkUpdateProperties(50, 0, 500, 20, "BU", 6))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new BulkUpdateProperties(50, 5000, 0, 20, "BU", 6))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new BulkUpdateProperties(50, 5000, 500, 20, "bu-", 6))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
