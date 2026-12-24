package com.setupsworks.marunthagam.modules.sync.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.notification.api.AlertRecipients;
import com.setupsworks.marunthagam.modules.notification.api.AlertSource.Finding;
import com.setupsworks.marunthagam.modules.sync.repository.DeviceAlertStore;

import org.junit.jupiter.api.Test;

/** Decision rules of the device-not-synced alert (NTF-05). */
class DeviceNotSyncedAlertSourceTest {

    private static final UUID TENANT = UUID.randomUUID();
    private static final LocalDate TODAY = LocalDate.of(2026, 12, 18);
    private static final Instant NOW = Instant.parse("2026-12-18T06:00:00Z");

    private final DeviceAlertStore store = mock(DeviceAlertStore.class);
    private final AlertRecipients recipients = mock(AlertRecipients.class);

    @Test
    void cutoffIsThresholdHoursBeforeNowAndAKeyHoldsTheLastSyncAndTheWeek() {
        UUID device = UUID.randomUUID();
        UUID person = UUID.randomUUID();
        Instant last = NOW.minus(Duration.ofHours(30));
        when(store.silentSince(TENANT, NOW.minus(Duration.ofHours(24)))).thenReturn(List.of(
                new DeviceAlertStore.Silent(device, "Counter 1", "Main shop", last, NOW.minus(Duration.ofDays(40)))));
        when(recipients.holdersOf(eq(TENANT), eq("sync.device.manage"))).thenReturn(List.of(person));

        List<Finding> found = new DeviceNotSyncedAlertSource(store, recipients).scan(TENANT, 24, TODAY, NOW);

        assertThat(found).hasSize(1);
        assertThat(found.getFirst().key()).isEqualTo(device + ":" + last.toEpochMilli() + ":2026-W51");
        assertThat(found.getFirst().notice().body()).contains("Counter 1", "Main shop", "17-12-2026");
        assertThat(found.getFirst().recipients()).containsExactly(person);
    }

    @Test
    void aDeviceThatNeverSyncedSaysSoAndKeysAsNever() {
        UUID device = UUID.randomUUID();
        when(store.silentSince(TENANT, NOW.minus(Duration.ofHours(1)))).thenReturn(List.of(
                new DeviceAlertStore.Silent(device, "Counter 2", "Main shop", null, NOW.minus(Duration.ofDays(2)))));
        Finding f = new DeviceNotSyncedAlertSource(store, recipients).scan(TENANT, 1, TODAY, NOW).getFirst();
        assertThat(f.key()).isEqualTo(device + ":never:2026-W51");
        assertThat(f.notice().body()).contains("has not synced since it was registered");
    }

    @Test
    void withoutANumberNothingIsRaised() {
        assertThat(new DeviceNotSyncedAlertSource(store, recipients).scan(TENANT, null, TODAY, NOW)).isEmpty();
    }
}
