package com.setupsworks.marunthagam.modules.platform.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.LocalDate;
import java.util.Map;

import com.setupsworks.marunthagam.modules.platform.service.AccessibilityProperties.Conformance;

import org.junit.jupiter.api.Test;
import org.springframework.boot.context.properties.bind.Binder;
import org.springframework.boot.context.properties.source.MapConfigurationPropertySource;

class AccessibilityPropertiesTest {

    private static AccessibilityProperties bind(Map<String, String> values) {
        return new Binder(new MapConfigurationPropertySource(values))
                .bind("meno.platform.accessibility", AccessibilityProperties.class)
                .orElseGet(() -> new AccessibilityProperties("WCAG 2.1", "AA", Conformance.PARTIAL, false, null, "", 0,
                        java.util.List.of(), java.util.List.of()));
    }

    @Test
    void emptyValuesFromTheEnvironmentMeanNotSetAndTheDefaultIsHonest() {
        var p = bind(Map.of("meno.platform.accessibility.reviewed-on", "", "meno.platform.accessibility.contact-email", "",
                "meno.platform.accessibility.response-days", "0", "meno.platform.accessibility.independently-audited", "false"));
        assertThat(p.reviewedOn()).isNull();
        assertThat(p.contactEmail()).isEmpty();
        assertThat(p.conformance()).isEqualTo(Conformance.PARTIAL);
        assertThat(p.independentlyAudited()).isFalse();
        assertThat(new AccessibilityStatementService(p).statement().responseDays()).isNull();
        assertThat(new AccessibilityStatementService(p).statement().contactEmail()).isNull();
    }

    @Test
    void valuesAreReadAndLinesAreTrimmed() {
        var p = bind(Map.of("meno.platform.accessibility.reviewed-on", "2026-12-01",
                "meno.platform.accessibility.contact-email", " help@example.test ",
                "meno.platform.accessibility.response-days", "5",
                "meno.platform.accessibility.measures[0]", "  Keyboard use.  ",
                "meno.platform.accessibility.measures[1]", " "));
        var s = new AccessibilityStatementService(p).statement();
        assertThat(s.reviewedOn()).isEqualTo(LocalDate.of(2026, 12, 1));
        assertThat(s.contactEmail()).isEqualTo("help@example.test");
        assertThat(s.responseDays()).isEqualTo(5);
        assertThat(s.measures()).containsExactly("Keyboard use.");
    }

    @Test
    void aBadValueStopsStartUpInsteadOfReachingTheirPublicPage() {
        assertThatThrownBy(() -> bind(Map.of("meno.platform.accessibility.level", "AAAA"))).hasRootCauseMessage("meno.platform.accessibility.level must be A, AA or AAA");
        assertThatThrownBy(() -> bind(Map.of("meno.platform.accessibility.contact-email", "not an email"))).hasRootCauseInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> bind(Map.of("meno.platform.accessibility.response-days", "91"))).hasRootCauseInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> bind(Map.of("meno.platform.accessibility.independently-audited", "true",
                "meno.platform.accessibility.conformance", "NONE"))).hasRootCauseInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> bind(Map.of("meno.platform.accessibility.limitations[0]", "x".repeat(401)))).hasRootCauseInstanceOf(IllegalArgumentException.class);
    }
}
