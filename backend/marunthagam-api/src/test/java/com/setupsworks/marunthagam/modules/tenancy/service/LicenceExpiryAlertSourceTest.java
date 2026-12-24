package com.setupsworks.marunthagam.modules.tenancy.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.notification.api.AlertRecipients;
import com.setupsworks.marunthagam.modules.notification.api.AlertSource.Finding;
import com.setupsworks.marunthagam.modules.notification.api.InAppNotifier.Severity;
import com.setupsworks.marunthagam.modules.tenancy.repository.LicenceAlertStore;

import org.junit.jupiter.api.Test;

/** Decision rules of the licence-expiry alert (NTF-05). */
class LicenceExpiryAlertSourceTest {

    private static final UUID TENANT = UUID.randomUUID();
    private static final LocalDate TODAY = LocalDate.of(2026, 12, 18);

    private final LicenceAlertStore store = mock(LicenceAlertStore.class);
    private final AlertRecipients recipients = mock(AlertRecipients.class);

    @Test
    void runningOutIsAWarningAndExpiredIsCriticalWithADifferentKey() {
        UUID soon = UUID.randomUUID();
        UUID gone = UUID.randomUUID();
        UUID person = UUID.randomUUID();
        when(store.endingBy(TENANT, TODAY.plusDays(30))).thenReturn(List.of(
                new LicenceAlertStore.RunningOut(gone, "DRUG_RETAIL", "TN-123", TODAY.minusDays(3), "Test Medicals", null),
                new LicenceAlertStore.RunningOut(soon, "FSSAI", "12345678901234", TODAY.plusDays(12), "Test Medicals",
                        "Main shop")));
        when(recipients.holdersOf(TENANT, "tenancy.firm.manage")).thenReturn(List.of(person));

        List<Finding> found = new LicenceExpiryAlertSource(store, recipients).scan(TENANT, 30, TODAY, Instant.now());

        assertThat(found).hasSize(2);
        assertThat(found.get(0).key()).isEqualTo(gone + ":" + TODAY.minusDays(3) + ":expired");
        assertThat(found.get(0).notice().severity()).isEqualTo(Severity.CRITICAL);
        assertThat(found.get(0).notice().title()).isEqualTo("Licence expired: drug retail licence TN-123");
        assertThat(found.get(1).key()).isEqualTo(soon + ":" + TODAY.plusDays(12) + ":expiring");
        assertThat(found.get(1).notice().severity()).isEqualTo(Severity.WARNING);
        assertThat(found.get(1).notice().body()).contains("Main shop", "30-12-2026");
        assertThat(found.get(1).recipients()).containsExactly(person);
        assertThat(found.get(1).notice().link()).isEqualTo("/compliance/licences");
    }

    @Test
    void expiringToday_isNotYetExpired() {
        when(store.endingBy(TENANT, TODAY.plusDays(1))).thenReturn(List.of(new LicenceAlertStore.RunningOut(
                UUID.randomUUID(), "NARCOTIC", "NARC-1", TODAY, "Test Medicals", null)));
        assertThat(new LicenceExpiryAlertSource(store, recipients).scan(TENANT, 1, TODAY, Instant.now()).getFirst()
                .key()).endsWith(":expiring");
    }
}
