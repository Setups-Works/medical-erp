package com.setupsworks.marunthagam.modules.sync.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.platform.api.TenantHealthProbe.HealthCheck;
import com.setupsworks.marunthagam.modules.platform.api.TenantHealthProbe.Status;
import com.setupsworks.marunthagam.modules.platform.api.TenantHealthProbe.Thresholds;
import com.setupsworks.marunthagam.modules.sync.repository.DeviceAlertStore;
import com.setupsworks.marunthagam.modules.sync.repository.DeviceAlertStore.Silent;

import org.junit.jupiter.api.Test;

/** Device sync lag (PLT-40): nothing registered, all fresh, amber, red, a device that never synced. */
class DeviceSyncHealthProbeTest {

    private static final Instant NOW = Instant.parse("2026-12-22T10:00:00Z");
    private static final Thresholds T = new Thresholds(24, 72, 24, 72, 7, 30, 36, 72, 2);
    private final DeviceAlertStore store = mock(DeviceAlertStore.class);
    private final DeviceSyncHealthProbe probe = new DeviceSyncHealthProbe(store);
    private final UUID tenant = UUID.randomUUID();

    private static Silent silent(String name, int hoursAgo, boolean neverSynced) {
        Instant at = NOW.minus(Duration.ofHours(hoursAgo));
        return new Silent(UUID.randomUUID(), name, "Main shop", neverSynced ? null : at, neverSynced ? at : at.minusSeconds(86_400));
    }

    @Test
    void noDeviceMeansNothingToSync() {
        when(store.activeCount(tenant)).thenReturn(0L);
        assertThat(probe.check(tenant, NOW, T).status()).isEqualTo(Status.NOT_APPLICABLE);
    }

    @Test
    void everyDeviceFreshIsHealthy() {
        when(store.activeCount(tenant)).thenReturn(3L);
        when(store.silentSince(any(), any())).thenReturn(List.of());
        HealthCheck c = probe.check(tenant, NOW, T);
        assertThat(c.status()).isEqualTo(Status.OK);
        assertThat(c.detail()).contains("All 3 devices").contains("24 hours");
    }

    @Test
    void aLateDeviceIsAmberAndNamesTheWorstFirstUpToTheLimit() {
        when(store.activeCount(tenant)).thenReturn(5L);
        when(store.silentSince(any(), any())).thenReturn(List.of(silent("Counter 1", 30, false), silent("Counter 2", 26, false), silent("Counter 3", 25, false)));
        HealthCheck c = probe.check(tenant, NOW, T);
        assertThat(c.status()).isEqualTo(Status.WARNING);
        assertThat(c.count()).isEqualTo(3);
        assertThat(c.items()).extracting(i -> i.label()).containsExactly("Counter 1 · Main shop", "Counter 2 · Main shop");
        assertThat(c.oldestAt()).isEqualTo(NOW.minus(Duration.ofHours(30)));
        assertThat(c.detail()).contains("3 of 5 devices");
        assertThat(c.fixPath()).isEqualTo("/admin/devices");
        assertThat(c.fixPermission()).isEqualTo("sync.device.view");
    }

    @Test
    void thePastTheCriticalLimitIsRedAndANeverSyncedDeviceCountsFromItsRegistration() {
        when(store.activeCount(tenant)).thenReturn(1L);
        when(store.silentSince(any(), any())).thenReturn(List.of(silent("Counter 9", 100, true)));
        HealthCheck c = probe.check(tenant, NOW, T);
        assertThat(c.status()).isEqualTo(Status.CRITICAL);
        assertThat(c.items().get(0).note()).isEqualTo("Never synced since it was registered");
        assertThat(c.detail()).contains("1 of 1 device has");
    }
}
