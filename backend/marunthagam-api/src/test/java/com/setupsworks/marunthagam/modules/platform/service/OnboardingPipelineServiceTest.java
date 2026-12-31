package com.setupsworks.marunthagam.modules.platform.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.platform.repository.OnboardingPipelineStore.Row;

import org.junit.jupiter.api.Test;

/** Which messages fit a business, and how the owner's address is hidden (PLT-28). */
class OnboardingPipelineServiceTest {

    @Test
    void theMessageFollowsWhereTheBusinessIs() {
        assertThat(OnboardingPipelineService.audience(row("ACTIVE", "VERIFY"))).isEqualTo("VERIFY");
        assertThat(OnboardingPipelineService.audience(row("ACTIVE", "BRANCHES"))).isEqualTo("SETUP");
        assertThat(OnboardingPipelineService.audience(row("ACTIVE", "GO_LIVE"))).isEqualTo("GO_LIVE");
        assertThat(OnboardingPipelineService.audience(row("ACTIVE", "LIVE"))).isEqualTo("LIVE");
    }

    @Test
    void aFinishedOrSuspendedBusinessIsNotReminded() {
        assertThat(OnboardingPipelineService.audience(row("ACTIVE", "FIRST_BILLS"))).isNull();
        assertThat(OnboardingPipelineService.audience(row("SUSPENDED", "BRANCHES"))).isNull();
    }

    @Test
    void addressesAreMasked() {
        assertThat(OnboardingPipelineService.maskEmail("owner@shop.test")).isEqualTo("o***@shop.test");
        assertThat(OnboardingPipelineService.maskEmail(null)).isNull();
        assertThat(OnboardingPipelineService.maskMobile("+919000000123")).isEqualTo("******0123");
        assertThat(OnboardingPipelineService.maskMobile(null)).isNull();
    }

    private static Row row(String status, String stage) {
        Instant at = Instant.parse("2026-12-01T00:00:00Z");
        return new Row(UUID.randomUUID(), "Test Medicals", "test", status, at, stage, at, 0, 0, at, false, null, null, null,
                null, 0, null);
    }
}
