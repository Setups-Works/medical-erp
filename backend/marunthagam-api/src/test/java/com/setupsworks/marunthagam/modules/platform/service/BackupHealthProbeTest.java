package com.setupsworks.marunthagam.modules.platform.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.platform.api.TenantHealthProbe.HealthCheck;
import com.setupsworks.marunthagam.modules.platform.api.TenantHealthProbe.Status;
import com.setupsworks.marunthagam.modules.platform.repository.BackupRunStore;
import com.setupsworks.marunthagam.modules.platform.repository.BackupRunStore.Run;

import org.junit.jupiter.api.Test;

/** The backup rules (PLT-40): none, fresh, stale, very stale, newest failed, never succeeded. */
class BackupHealthProbeTest {

    private static final Instant NOW = Instant.parse("2026-12-22T10:00:00Z");
    private final BackupRunStore store = mock(BackupRunStore.class);
    private final BackupHealthProbe probe = new BackupHealthProbe(store);
    private final HealthProperties props = new HealthProperties(24, 72, 24, 72, 7, 30, 36, 72, 5);

    private static Run ok(int hoursAgo) {
        return new Run("SUCCEEDED", NOW.minus(Duration.ofHours(hoursAgo)), true, null);
    }

    private static Run failed(int hoursAgo) {
        return new Run("FAILED", NOW.minus(Duration.ofHours(hoursAgo)), false, "The backup stopped with an error.");
    }

    private HealthCheck run(List<Run> recent, Run good) {
        when(store.latest(3)).thenReturn(recent);
        when(store.latestSucceeded()).thenReturn(good);
        return probe.check(UUID.randomUUID(), NOW, props.thresholds());
    }

    @Test
    void noBackupRecordedIsAmber() {
        HealthCheck c = run(List.of(), null);
        assertThat(c.status()).isEqualTo(Status.WARNING);
        assertThat(c.detail()).contains("No backup has been recorded");
    }

    @Test
    void aFreshBackupIsHealthyAndNeedsNoFix() {
        HealthCheck c = run(List.of(ok(5)), ok(5));
        assertThat(c.status()).isEqualTo(Status.OK);
        assertThat(c.detail()).contains("5 hours ago");
        assertThat(c.fixPath()).isNull();
        assertThat(c.items()).hasSize(1);
    }

    @Test
    void anOldBackupGoesAmberThenRed() {
        assertThat(run(List.of(ok(40)), ok(40)).status()).isEqualTo(Status.WARNING);
        HealthCheck red = run(List.of(ok(80)), ok(80));
        assertThat(red.status()).isEqualTo(Status.CRITICAL);
        assertThat(red.detail()).contains("3 days ago");
        assertThat(red.oldestAt()).isEqualTo(NOW.minus(Duration.ofHours(80)));
    }

    @Test
    void aFailedNewestRunIsRedEvenWhenTheLastGoodOneIsFresh() {
        HealthCheck c = run(List.of(failed(1), ok(20)), ok(20));
        assertThat(c.status()).isEqualTo(Status.CRITICAL);
        assertThat(c.detail()).contains("newest backup failed").contains("20 hours ago");
        assertThat(c.items().get(0).label()).isEqualTo("Backup failed");
    }

    @Test
    void neverSucceededIsRed() {
        HealthCheck c = run(List.of(failed(2), failed(26)), null);
        assertThat(c.status()).isEqualTo(Status.CRITICAL);
        assertThat(c.detail()).contains("No backup has finished successfully");
    }
}
