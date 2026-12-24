package com.setupsworks.marunthagam.modules.platform;

import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.List;

import com.setupsworks.marunthagam.modules.platform.service.TrustCentreProperties;

import org.junit.jupiter.api.Test;

/** SEC-18: a penetration test cannot be claimed without saying who did it and when. */
class TrustCentreTest {

    @Test
    void aCompletedTestNeedsItsDateAndTester() {
        var claimed = new TrustCentreProperties.Vapt(true, null, "", "");
        assertThatThrownBy(() -> new TrustCentreProperties(null, "", List.of(), claimed, List.of(), List.of(), List.of()))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
