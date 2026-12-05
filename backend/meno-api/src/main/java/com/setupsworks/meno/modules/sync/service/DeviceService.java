package com.setupsworks.meno.modules.sync.service;

import java.time.Clock;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

import com.setupsworks.meno.common.error.MenoException;
import com.setupsworks.meno.modules.audit.api.AuditAction;
import com.setupsworks.meno.modules.audit.api.AuditEntity;
import com.setupsworks.meno.modules.audit.api.AuditEvent;
import com.setupsworks.meno.modules.audit.api.AuditRecorder;
import com.setupsworks.meno.modules.sync.domain.Device;
import com.setupsworks.meno.modules.sync.repository.DeviceRepository;
import com.setupsworks.meno.modules.tenancy.api.BranchDirectory;
import com.setupsworks.meno.modules.tenancy.api.BranchDirectory.BranchSummary;
import com.setupsworks.meno.modules.tenancy.api.OnboardingSteps;
import com.setupsworks.meno.security.PermissionChecker;
import com.setupsworks.meno.security.TenantContext;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Device registration (AUT-11, onboarding "Devices" step). A device belongs to one branch and is retired, never
 * deleted. Reads need {@code sync.device.view}, writes {@code sync.device.manage}. Rules (this task's own, for
 * Prakalya to confirm): a name is unique among a branch's active devices, ignoring case; a retired device frees its
 * name; branch is fixed once registered. Not yet: the plan's device limit (needs the plan catalogue, PLT-14).
 */
@Service
public class DeviceService {

    public static final String VIEW = "sync.device.view";
    public static final String MANAGE = "sync.device.manage";
    static final String DEVICES_STEP = "DEVICES";

    private final DeviceRepository devices;
    private final BranchDirectory branches;
    private final OnboardingSteps onboardingSteps;
    private final PermissionChecker permissions;
    private final AuditRecorder audit;
    private final Clock clock;

    DeviceService(DeviceRepository devices, BranchDirectory branches, OnboardingSteps onboardingSteps,
            PermissionChecker permissions, AuditRecorder audit, Clock clock) {
        this.devices = devices;
        this.branches = branches;
        this.onboardingSteps = onboardingSteps;
        this.permissions = permissions;
        this.audit = audit;
        this.clock = clock;
    }

    public record DeviceView(UUID id, UUID branchId, String branchName, String name, boolean active,
            Instant lastSyncAt, Instant registeredAt, long version) {
    }

    /** API_GUIDELINES.md page envelope. */
    public record DevicePage(List<DeviceView> items, int page, int size, long totalItems, int totalPages) {
    }

    public record DeviceBranchOption(UUID id, String name, String code, boolean headOffice) {
    }

    public record DeviceOptions(List<DeviceBranchOption> branches) {
    }

    public record NewDevice(UUID branchId, String name) {
    }

    public record DeviceChange(String name, boolean active, long version) {
    }

    @Transactional(readOnly = true)
    public DevicePage list(int page, int size) {
        permissions.require(VIEW);
        UUID tenantId = TenantContext.requireTenantId();
        Page<Device> rows = devices.findByTenantIdOrderByCreatedAtDescIdDesc(tenantId, PageRequest.of(page, size));
        Map<UUID, String> names = branchNames(tenantId);
        return new DevicePage(rows.getContent().stream().map(d -> view(d, names)).toList(), page, size,
                rows.getTotalElements(), rows.getTotalPages());
    }

    @Transactional(readOnly = true)
    public DeviceOptions options() {
        permissions.require(VIEW);
        return new DeviceOptions(branches.branches(TenantContext.requireTenantId()).stream()
                .map(b -> new DeviceBranchOption(b.id(), b.name(), b.code(), b.headOffice())).toList());
    }

    @Transactional
    public DeviceView register(NewDevice c) {
        permissions.require(MANAGE);
        UUID tenantId = TenantContext.requireTenantId();
        Map<UUID, String> names = branchNames(tenantId);
        if (!names.containsKey(c.branchId())) {
            throw new MenoException(HttpStatus.BAD_REQUEST, "SYNC_DEVICE_BRANCH_INVALID",
                    "Choose one of your branches.").setProperty("field", "branchId");
        }
        String name = c.name().strip();
        if (devices.existsByTenantIdAndBranchIdAndStatusAndNameIgnoreCase(tenantId, c.branchId(),
                Device.Status.ACTIVE, name)) {
            throw nameTaken();
        }
        UUID by = TenantContext.userId().orElse(null);
        Device device = devices.saveAndFlush(new Device(tenantId, c.branchId(), name, by, clock.instant()));
        Map<String, Object> after = new LinkedHashMap<>();
        after.put("name", name);
        after.put("branch", names.get(c.branchId()));
        after.put("status", Device.Status.ACTIVE.name());
        audit.record(AuditEvent.of(AuditAction.CREATE, AuditEntity.DEVICE, device.getId(),
                "Registered device " + name + " at " + names.get(c.branchId())).after(after));
        onboardingSteps.markDone(tenantId, DEVICES_STEP);
        return view(device, names);
    }

    @Transactional
    public DeviceView update(UUID id, DeviceChange c) {
        permissions.require(MANAGE);
        UUID tenantId = TenantContext.requireTenantId();
        Device device = devices.findByIdAndTenantId(id, tenantId).orElseThrow(DeviceService::notFound);
        if (device.getVersion() != c.version()) {
            throw new MenoException(HttpStatus.CONFLICT, "COMMON_VERSION_CONFLICT",
                    "Someone else changed this just now. Reload to see the latest and try again.");
        }
        Map<UUID, String> names = branchNames(tenantId);
        String name = c.name().strip();
        Device.Status status = c.active() ? Device.Status.ACTIVE : Device.Status.RETIRED;
        Map<String, Object> before = new LinkedHashMap<>();
        Map<String, Object> after = new LinkedHashMap<>();
        if (!device.getName().equals(name)) {
            before.put("name", device.getName());
            after.put("name", name);
        }
        if (device.getStatus() != status) {
            before.put("status", device.getStatus().name());
            after.put("status", status.name());
        }
        if (before.isEmpty()) {
            return view(device, names); // nothing changed: no new version, no audit entry
        }
        if (status == Device.Status.ACTIVE && devices.existsByTenantIdAndBranchIdAndStatusAndNameIgnoreCaseAndIdNot(
                tenantId, device.getBranchId(), Device.Status.ACTIVE, name, id)) {
            throw nameTaken();
        }
        boolean retired = status == Device.Status.RETIRED && device.getStatus() == Device.Status.ACTIVE;
        device.change(name, status, TenantContext.userId().orElse(null), clock.instant());
        Device saved = devices.saveAndFlush(device);
        audit.record(AuditEvent.of(retired ? AuditAction.DEACTIVATE : AuditAction.UPDATE, AuditEntity.DEVICE, id,
                (retired ? "Retired device " : "Changed device ") + name).before(before).after(after));
        return view(saved, names);
    }

    private Map<UUID, String> branchNames(UUID tenantId) {
        return branches.branches(tenantId).stream().collect(Collectors.toMap(BranchSummary::id,
                BranchSummary::name, (a, b) -> a, LinkedHashMap::new));
    }

    private static DeviceView view(Device d, Map<UUID, String> branchNames) {
        return new DeviceView(d.getId(), d.getBranchId(), branchNames.getOrDefault(d.getBranchId(), ""), d.getName(),
                d.getStatus() == Device.Status.ACTIVE, d.getLastSyncAt(), d.getCreatedAt(), d.getVersion());
    }

    private static MenoException nameTaken() {
        return new MenoException(HttpStatus.CONFLICT, "SYNC_DEVICE_NAME_TAKEN",
                "This branch already has an active device with that name. Choose another name.")
                        .setProperty("field", "name");
    }

    private static MenoException notFound() {
        return new MenoException(HttpStatus.NOT_FOUND, "SYNC_DEVICE_NOT_FOUND", "This device doesn't exist.");
    }
}
