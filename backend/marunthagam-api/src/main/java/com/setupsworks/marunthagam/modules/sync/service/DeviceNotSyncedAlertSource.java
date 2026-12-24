package com.setupsworks.marunthagam.modules.sync.service;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.notification.api.AlertRecipients;
import com.setupsworks.marunthagam.modules.notification.api.AlertSource;
import com.setupsworks.marunthagam.modules.notification.api.InAppNotifier.Notice;
import com.setupsworks.marunthagam.modules.notification.api.InAppNotifier.Severity;
import com.setupsworks.marunthagam.modules.sync.repository.DeviceAlertStore;

import org.springframework.stereotype.Service;

/**
 * DEVICE_NOT_SYNCED (NTF-05): an ACTIVE device that has not synced for more than the business's number of hours. A
 * device that never synced counts from the day it was registered. Raised again each ISO week while it stays silent
 * (a new sync and a new silence give a new last-sync time, so a new key). Retired devices are not watched. Tells the
 * people who manage devices.
 */
@Service
class DeviceNotSyncedAlertSource implements AlertSource {

    static final String CODE = "DEVICE_NOT_SYNCED";
    static final String RECIPIENT_PERMISSION = DeviceService.MANAGE;
    private static final ZoneId ZONE = ZoneId.of("Asia/Kolkata");
    private static final DateTimeFormatter WHEN = DateTimeFormatter.ofPattern("dd-MM-yyyy HH:mm").withZone(ZONE);

    private final DeviceAlertStore store;
    private final AlertRecipients recipients;

    DeviceNotSyncedAlertSource(DeviceAlertStore store, AlertRecipients recipients) {
        this.store = store;
        this.recipients = recipients;
    }

    @Override
    public String code() {
        return CODE;
    }

    @Override
    public List<Finding> scan(UUID tenantId, Integer threshold, LocalDate today, Instant now) {
        if (threshold == null) {
            return List.of();
        }
        List<DeviceAlertStore.Silent> devices = store.silentSince(tenantId, now.minus(Duration.ofHours(threshold)));
        if (devices.isEmpty()) {
            return List.of();
        }
        List<UUID> people = recipients.holdersOf(tenantId, RECIPIENT_PERMISSION);
        String week = AlertSource.week(today);
        return devices.stream().map(d -> {
            String last = d.lastSyncAt() == null ? "never"
                    : String.valueOf(d.lastSyncAt().toEpochMilli());
            String body = d.lastSyncAt() == null
                    ? "The device " + d.name() + " at " + d.branchName() + " has not synced since it was registered on "
                            + WHEN.format(d.registeredAt()) + "."
                    : "The device " + d.name() + " at " + d.branchName() + " last synced on " + WHEN.format(d.lastSyncAt())
                            + ".";
            return new Finding(d.deviceId() + ":" + last + ":" + week, people,
                    new Notice(CODE, Severity.WARNING, AlertSource.cut("Device not synced: " + d.name(), 120),
                            AlertSource.cut(body, 500), "/onboarding/devices"));
        }).toList();
    }
}
