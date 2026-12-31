package com.setupsworks.marunthagam.modules.platform.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;

import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.modules.platform.repository.DisclosureStore;
import com.setupsworks.marunthagam.modules.platform.repository.DisclosureStore.Credit;
import com.setupsworks.marunthagam.modules.platform.repository.SecurityStore;
import com.setupsworks.marunthagam.modules.platform.repository.SecurityStore.Severity;

import org.junit.jupiter.api.Test;
import org.springframework.boot.context.properties.bind.Binder;
import org.springframework.boot.context.properties.source.MapConfigurationPropertySource;

class DisclosureServiceTest {

    private static final Clock NOW = Clock.fixed(Instant.parse("2026-12-22T10:15:00Z"), ZoneOffset.UTC);

    private static DisclosureProperties props(Map<String, String> values) {
        return new Binder(new MapConfigurationPropertySource(values)).bind("meno.platform.disclosure", DisclosureProperties.class)
                .orElseGet(() -> new DisclosureProperties("", "", 180, 3, 7, "en", "", false, List.of(), List.of(), List.of(), List.of()));
    }

    private static DisclosureService service(DisclosureProperties p) {
        var store = mock(DisclosureStore.class);
        when(store.published()).thenReturn(List.of(new Credit(java.util.UUID.randomUUID(), "A. Reporter", "https://example.test/a", "Rate limit gap",
                "HIGH", LocalDate.of(2026, 11, 1), LocalDate.of(2026, 11, 20), true, 1)));
        var security = mock(SecurityStore.class);
        when(security.severities()).thenReturn(List.of(new Severity("CRITICAL", "Critical", 7), new Severity("HIGH", "High", 30)));
        return new DisclosureService(p, store, security, NOW);
    }

    private static final Map<String, String> SET = Map.of("meno.platform.disclosure.contact", "security@example.test",
            "meno.platform.disclosure.base-url", "https://app.example.test/");

    @Test
    void securityTxtHasTheRequiredFieldsAndExpiresBeforeAYear() {
        String txt = service(props(SET)).securityTxt();
        assertThat(txt).contains("Contact: mailto:security@example.test\n")
                .contains("Expires: 2027-06-20T00:00:00Z\n")
                .contains("Canonical: https://app.example.test/.well-known/security.txt\n")
                .contains("Policy: https://app.example.test/security/disclosure/\n")
                .contains("Preferred-Languages: en\n")
                .doesNotContain("Encryption:");
        assertThat(service(props(Map.of("meno.platform.disclosure.contact", "s@example.test", "meno.platform.disclosure.base-url", "https://x.test",
                "meno.platform.disclosure.encryption-url", "https://x.test/key.asc"))).securityTxt()).contains("Encryption: https://x.test/key.asc");
    }

    @Test
    void withoutAContactOrAddressNothingIsServed() {
        assertThatThrownBy(() -> service(props(Map.of())).securityTxt()).isInstanceOf(MarunthagamException.class)
                .hasMessage("No security contact is set up yet.");
        assertThatThrownBy(() -> service(props(Map.of("meno.platform.disclosure.contact", "s@example.test"))).securityTxt())
                .isInstanceOf(MarunthagamException.class);
        assertThat(service(props(Map.of())).policy().securityTxtUrl()).isNull();
    }

    @Test
    void thePolicyShowsTheSameFixDaysAsTheFindingsRegisterAndOnlyPublishedCredits() {
        var policy = service(props(SET)).policy();
        assertThat(policy.fixTargets()).extracting("severity", "days").containsExactly(org.assertj.core.groups.Tuple.tuple("CRITICAL", 7), org.assertj.core.groups.Tuple.tuple("HIGH", 30));
        assertThat(policy.acknowledgeDays()).isEqualTo(3);
        assertThat(policy.triageDays()).isEqualTo(7);
        assertThat(policy.hallOfFame()).extracting("reporterName").containsExactly("A. Reporter");
        assertThat(policy.securityTxtUrl()).isEqualTo("https://app.example.test/.well-known/security.txt");
    }

    @Test
    void theSafeHarbourParagraphIsHiddenUntilItIsSwitchedOn() {
        var lines = Map.of("meno.platform.disclosure.safe-harbour[0]", "We will not sue you.");
        assertThat(service(props(lines)).policy().safeHarbour()).isFalse();
        assertThat(service(props(lines)).policy().safeHarbourText()).isEmpty();
        var on = new java.util.HashMap<>(lines);
        on.put("meno.platform.disclosure.safe-harbour-enabled", "true");
        assertThat(service(props(on)).policy().safeHarbourText()).containsExactly("We will not sue you.");
    }

    @Test
    void aBadValueStopsStartUp() {
        assertThatThrownBy(() -> props(Map.of("meno.platform.disclosure.contact", "nope"))).hasRootCauseInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> props(Map.of("meno.platform.disclosure.base-url", "http://insecure.test"))).hasRootCauseInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> props(Map.of("meno.platform.disclosure.validity-days", "400"))).hasRootCauseInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> props(Map.of("meno.platform.disclosure.acknowledge-days", "10", "meno.platform.disclosure.triage-days", "5")))
                .hasRootCauseInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> props(Map.of("meno.platform.disclosure.languages", "english!"))).hasRootCauseInstanceOf(IllegalArgumentException.class);
    }
}
