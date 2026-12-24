package com.setupsworks.marunthagam.modules.sync.service;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.platform.api.TenantHealthProbe;
import com.setupsworks.marunthagam.modules.sync.repository.DeviceAlertStore;
import com.setupsworks.marunthagam.modules.sync.repository.DeviceAlertStore.Silent;

import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Device sync lag (PLT-40): ACTIVE devices that have not synced for longer than the warn limit; a device that never
 * synced counts from the day it was registered (the same rule as the DEVICE_NOT_SYNCED alert, NTF-05). Red when the
 * oldest one is past the critical limit. Retired devices are not watched. The fix is the Devices page.
 */
@Component
@Order(10)
class DeviceSyncHealthProbe implements TenantHealthProbe {

    static final String CODE = "DEVICE_SYNC";
    static final String TITLE = "Device sync";

    private final DeviceAlertStore store;

    DeviceSyncHealthProbe(DeviceAlertStore store) {
        this.store = store;
    }

    @Override
    public String code() {
        return CODE;
    }

    @Override
    public String title() {
        return TITLE;
    }

    @Override
    @Transactional(readOnly = true)
    public HealthCheck check(UUID tenantId, Instant now, Thresholds t) {
        long active = store.activeCount(tenantId);
        if (active == 0) {
            return HealthCheck.notApplicable(CODE, TITLE, "No counter computer is registered yet, so nothing needs to sync.");
        }
        List<Silent> late = store.silentSince(tenantId, now.minus(Duration.ofHours(t.syncWarnHours())));
        if (late.isEmpty()) {
            return HealthCheck.ok(CODE, TITLE, "All " + active + (active == 1 ? " device has" : " devices have")
                    + " synced in the last " + t.syncWarnHours() + " hours.");
        }
        Instant oldest = since(late.get(0));
        Status status = Thresholds.byAge(Duration.between(oldest, now), t.syncWarnHours(), t.syncCriticalHours());
        List<Item> items = late.stream().limit(t.maxItems())
                .map(d -> new Item(d.name() + " · " + d.branchName(), since(d),
                        d.lastSyncAt() == null ? "Never synced since it was registered" : null))
                .toList();
        return new HealthCheck(CODE, TITLE, status, late.size(), oldest,
                late.size() + " of " + active + (active == 1 ? " device has" : " devices have")
                        + " not synced for over " + t.syncWarnHours() + " hours.",
                "Switch the counter computer on and connect it to the internet. Retire a computer you no longer use.",
                items, "Open Devices", "/admin/devices", DeviceService.VIEW);
    }

    private static Instant since(Silent d) {
        return d.lastSyncAt() != null ? d.lastSyncAt() : d.registeredAt();
    }
}
