package com.setupsworks.marunthagam.modules.tenancy.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.tenancy.domain.SupportGrantee;
import com.setupsworks.marunthagam.modules.tenancy.domain.SupportScope;
import com.setupsworks.marunthagam.modules.tenancy.repository.HelpStore.GrantRow;
import com.setupsworks.marunthagam.modules.tenancy.service.HelpProperties.CallWindow;

import org.junit.jupiter.api.Test;

/** Pure rules of set-up help: the configured limits must be coherent, and a grant's status is read from "active". */
class HelpPropertiesTest {

    private static final List<CallWindow> WINDOWS = List.of(new CallWindow("MORNING", "Morning"));

    private static HelpProperties props(List<CallWindow> windows, int min, int def, int max) {
        return new HelpProperties("Asia/Kolkata", windows, 30, min, def, max, 50, 20, 100, null);
    }

    @Test
    void acceptsCoherentLimits() {
        assertThat(props(WINDOWS, 1, 24, 168).maxHours()).isEqualTo(168);
        assertThat(props(WINDOWS, 1, 1, 1).defaultHours()).isEqualTo(1);
    }

    @Test
    void refusesIncoherentLimits() {
        assertThatThrownBy(() -> props(WINDOWS, 0, 24, 168)).isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> props(WINDOWS, 5, 4, 168)).isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> props(WINDOWS, 1, 200, 168)).isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> props(WINDOWS, 1, 24, 721)).as("above the database ceiling").isInstanceOf(IllegalStateException.class);
    }

    @Test
    void needsAtLeastOneWellFormedCallWindow() {
        assertThatThrownBy(() -> props(null, 1, 24, 168)).isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> props(List.of(), 1, 24, 168)).isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> props(List.of(new CallWindow("morning", "x")), 1, 24, 168)).isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> props(List.of(new CallWindow("MORNING", " ")), 1, 24, 168)).isInstanceOf(IllegalStateException.class);
    }

    @Test
    void aGrantIsActiveOnlyWhenTheDatabaseSaysSoAndOtherwiseReadsAsRevokedOrExpired() {
        assertThat(row("ACTIVE", true).effectiveStatus()).isEqualTo("ACTIVE");
        assertThat(row("ACTIVE", false).effectiveStatus()).as("marked active but out of time").isEqualTo("EXPIRED");
        assertThat(row("EXPIRED", false).effectiveStatus()).isEqualTo("EXPIRED");
        assertThat(row("REVOKED", false).effectiveStatus()).isEqualTo("REVOKED");
    }

    private static GrantRow row(String stored, boolean active) {
        Instant t = Instant.parse("2026-12-17T10:00:00Z");
        return new GrantRow(UUID.randomUUID(), SupportScope.VIEW, SupportGrantee.SUPPORT, null, stored, active, 24, t,
                UUID.randomUUID(), t.plusSeconds(86400), null, null, null, 0, 0);
    }
}
