package com.setupsworks.marunthagam.modules.sync.service;

import java.time.Clock;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.modules.audit.api.AuditAction;
import com.setupsworks.marunthagam.modules.audit.api.AuditEntity;
import com.setupsworks.marunthagam.modules.audit.api.AuditEvent;
import com.setupsworks.marunthagam.modules.audit.api.AuditRecorder;
import com.setupsworks.marunthagam.modules.sync.domain.Counter;
import com.setupsworks.marunthagam.modules.sync.domain.Device;
import com.setupsworks.marunthagam.modules.sync.repository.CounterRepository;
import com.setupsworks.marunthagam.modules.sync.repository.DeviceRepository;
import com.setupsworks.marunthagam.modules.tenancy.api.BranchDirectory;
import com.setupsworks.marunthagam.modules.tenancy.api.BranchDirectory.BranchSummary;
import com.setupsworks.marunthagam.modules.tenancy.api.LookupLists;
import com.setupsworks.marunthagam.modules.tenancy.api.OnboardingSteps;
import com.setupsworks.marunthagam.security.PermissionChecker;
import com.setupsworks.marunthagam.security.TenantContext;

import com.setupsworks.marunthagam.modules.subscription.api.EntitlementGuard;
import com.setupsworks.marunthagam.modules.subscription.api.LicenseCertificates;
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
    private final CounterRepository counters;
    private final BranchDirectory branches;
    private final LookupLists lookups;
    private final SyncProperties properties;
    private final OnboardingSteps onboardingSteps;
    private final PermissionChecker permissions;
    private final AuditRecorder audit;
    private final Clock clock;
    private final EntitlementGuard entitlements;
    private final LicenseCertificates certificates;

    DeviceService(DeviceRepository devices, CounterRepository counters, BranchDirectory branches,
            LookupLists lookups, SyncProperties properties, OnboardingSteps onboardingSteps,
            PermissionChecker permissions, AuditRecorder audit, Clock clock, EntitlementGuard entitlements,
            LicenseCertificates certificates) {
        this.entitlements = entitlements;
        this.certificates = certificates;
        this.devices = devices;
        this.counters = counters;
        this.branches = branches;
        this.lookups = lookups;
        this.properties = properties;
        this.onboardingSteps = onboardingSteps;
        this.permissions = permissions;
        this.audit = audit;
        this.clock = clock;
    }

    public record DeviceView(UUID id, UUID branchId, String branchName, String name, boolean active,
            UUID counterId, String counterName, Instant lastSyncAt, Instant registeredAt, long version) {
    }

    /** API_GUIDELINES.md page envelope. */
    public record DevicePage(List<DeviceView> items, int page, int size, long totalItems, int totalPages) {
    }

    public record DeviceBranchOption(UUID id, String name, String code, boolean headOffice) {
    }

    public record PaperSizeOption(String code, String label) {
    }

    /** Branches, plus the paper sizes (platform list) and the most copies a printer profile may ask for. */
    public record DeviceOptions(List<DeviceBranchOption> branches, List<PaperSizeOption> paperSizes, int maxCopies) {
    }

    public record NewDevice(UUID branchId, String name) {
    }

    public record DeviceChange(String name, boolean active, long version) {
    }

    /** {@code counterId} null = take the device off its counter. */
    public record CounterAssignment(UUID counterId, long version) {
    }

    @Transactional(readOnly = true)
    public DevicePage list(int page, int size) {
        permissions.require(VIEW);
        UUID tenantId = TenantContext.requireTenantId();
        Page<Device> rows = devices.findByTenantIdOrderByCreatedAtDescIdDesc(tenantId, PageRequest.of(page, size));
        Map<UUID, String> names = branchNames(tenantId);
        Map<UUID, String> counterNames = counterNames(tenantId);
        return new DevicePage(rows.getContent().stream().map(d -> view(d, names, counterNames)).toList(), page, size,
                rows.getTotalElements(), rows.getTotalPages());
    }

    @Transactional(readOnly = true)
    public DeviceOptions options() {
        permissions.require(VIEW);
        return new DeviceOptions(branches.branches(TenantContext.requireTenantId()).stream()
                .map(b -> new DeviceBranchOption(b.id(), b.name(), b.code(), b.headOffice())).toList(),
                lookups.options(PrinterProfileService.PAPER_SIZE_LIST).stream()
                        .map(o -> new PaperSizeOption(o.code(), o.label())).toList(),
                properties.printerMaxCopies());
    }

    /** Is this computer still allowed? Any signed-in person of the business may ask, so a counter PC can wipe itself. */
    @io.swagger.v3.oas.annotations.media.Schema(name = "DeviceStatus")
    public record DeviceStatus(UUID id, boolean active, String licenseCertificate) {
    }

    @Transactional(readOnly = true)
    public DeviceStatus status(UUID id) {
        Device device = devices.findByIdAndTenantId(id, TenantContext.requireTenantId()).orElseThrow(DeviceService::notFound);
        boolean active = device.getStatus() == Device.Status.ACTIVE;
        return new DeviceStatus(device.getId(), active,
                active ? certificates.forTenant(TenantContext.requireTenantId()).orElse(null) : null);
    }

    /** SEC-02: the public half of the key the computer holds; the private half never leaves it. */
    @Transactional
    public void registerKey(UUID id, String publicKey) {
        permissions.require(MANAGE);
        Device device = devices.findByIdAndTenantId(id, TenantContext.requireTenantId()).orElseThrow(DeviceService::notFound);
        if (OfflineSignature.publicKey(publicKey) == null) {
            throw new MarunthagamException(HttpStatus.UNPROCESSABLE_ENTITY, "SYNC_DEVICE_KEY_INVALID",
                    "That is not an Ed25519 public key.");
        }
        device.registerKey(publicKey, clock.instant());
        audit.record(AuditEvent.of(AuditAction.UPDATE, AuditEntity.DEVICE, id, "Signing key registered"));
    }

    /** LIC-05: a registered computer counts against the plan; retiring one frees its place. */
    private void requireFreeSlot(UUID tenantId) {
        entitlements.requireRoomForOneMore(EntitlementGuard.Capacity.DEVICES,
                devices.countByTenantIdAndStatus(tenantId, Device.Status.ACTIVE));
    }

    @Transactional
    public DeviceView register(NewDevice c) {
        permissions.require(MANAGE);
        UUID tenantId = TenantContext.requireTenantId();
        Map<UUID, String> names = branchNames(tenantId);
        if (!names.containsKey(c.branchId())) {
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "SYNC_DEVICE_BRANCH_INVALID",
                    "Choose one of your branches.").setProperty("field", "branchId");
        }
        String name = c.name().strip();
        if (devices.existsByTenantIdAndBranchIdAndStatusAndNameIgnoreCase(tenantId, c.branchId(),
                Device.Status.ACTIVE, name)) {
            throw nameTaken();
        }
        requireFreeSlot(tenantId);
        UUID by = TenantContext.userId().orElse(null);
        Device device = devices.saveAndFlush(new Device(tenantId, c.branchId(), name, by, clock.instant()));
        Map<String, Object> after = new LinkedHashMap<>();
        after.put("name", name);
        after.put("branch", names.get(c.branchId()));
        after.put("status", Device.Status.ACTIVE.name());
        audit.record(AuditEvent.of(AuditAction.CREATE, AuditEntity.DEVICE, device.getId(),
                "Registered device " + name + " at " + names.get(c.branchId())).after(after));
        onboardingSteps.markDone(tenantId, DEVICES_STEP);
        return view(device, names, Map.of());
    }

    @Transactional
    public DeviceView update(UUID id, DeviceChange c) {
        permissions.require(MANAGE);
        UUID tenantId = TenantContext.requireTenantId();
        Device device = devices.findByIdAndTenantId(id, tenantId).orElseThrow(DeviceService::notFound);
        if (device.getVersion() != c.version()) {
            throw versionConflict();
        }
        Map<UUID, String> names = branchNames(tenantId);
        Map<UUID, String> counterNames = counterNames(tenantId);
        String name = c.name().strip();
        Device.Status status = c.active() ? Device.Status.ACTIVE : Device.Status.RETIRED;
        if (status == Device.Status.ACTIVE && device.getStatus() != Device.Status.ACTIVE) {
            requireFreeSlot(tenantId);
        }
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
            return view(device, names, counterNames); // nothing changed: no new version, no audit entry
        }
        if (status == Device.Status.ACTIVE && devices.existsByTenantIdAndBranchIdAndStatusAndNameIgnoreCaseAndIdNot(
                tenantId, device.getBranchId(), Device.Status.ACTIVE, name, id)) {
            throw nameTaken();
        }
        boolean retired = status == Device.Status.RETIRED && device.getStatus() == Device.Status.ACTIVE;
        if (status == Device.Status.RETIRED && device.getCounterId() != null) {
            before.put("counter", counterNames.get(device.getCounterId()));
            after.put("counter", null); // retiring takes the device off its counter
        }
        device.change(name, status, TenantContext.userId().orElse(null), clock.instant());
        Device saved = devices.saveAndFlush(device);
        audit.record(AuditEvent.of(retired ? AuditAction.DEACTIVATE : AuditAction.UPDATE, AuditEntity.DEVICE, id,
                (retired ? "Retired device " : "Changed device ") + name).before(before).after(after));
        return view(saved, names, counterNames);
    }

    /**
     * Assign a device to a counter of its own branch, or take it off (counterId null). The counter is row-locked so
     * it can't be made inactive at the same moment. Retired device: 409; counter of another branch: 422; inactive
     * counter: 409. Unchanged = no new version, no audit entry.
     */
    @Transactional
    public DeviceView assignCounter(UUID id, CounterAssignment c) {
        permissions.require(MANAGE);
        UUID tenantId = TenantContext.requireTenantId();
        Device device = devices.findByIdAndTenantId(id, tenantId).orElseThrow(DeviceService::notFound);
        if (device.getVersion() != c.version()) {
            throw versionConflict();
        }
        Map<UUID, String> names = branchNames(tenantId);
        Map<UUID, String> counterNames = counterNames(tenantId);
        if (Objects.equals(device.getCounterId(), c.counterId())) {
            return view(device, names, counterNames);
        }
        if (device.getStatus() != Device.Status.ACTIVE) {
            throw new MarunthagamException(HttpStatus.CONFLICT, "SYNC_DEVICE_RETIRED",
                    "This device is retired. Bring it back before choosing a counter.");
        }
        if (c.counterId() != null) {
            Counter counter = counters.lockByIdAndTenantId(c.counterId(), tenantId).orElseThrow(
                    () -> new MarunthagamException(HttpStatus.BAD_REQUEST, "SYNC_COUNTER_INVALID",
                            "Choose one of this branch's counters.").setProperty("field", "counterId"));
            if (!counter.getBranchId().equals(device.getBranchId())) {
                throw new MarunthagamException(HttpStatus.UNPROCESSABLE_ENTITY, "SYNC_COUNTER_BRANCH_MISMATCH",
                        "That counter belongs to another branch. Choose a counter of the device's branch.")
                                .setProperty("field", "counterId");
            }
            if (!counter.isActive()) {
                throw new MarunthagamException(HttpStatus.CONFLICT, "SYNC_COUNTER_INACTIVE",
                        "That counter is inactive. Choose an active counter or make it active first.")
                                .setProperty("field", "counterId");
            }
        }
        Map<String, Object> before = new LinkedHashMap<>();
        Map<String, Object> after = new LinkedHashMap<>();
        before.put("counter", device.getCounterId() == null ? null : counterNames.get(device.getCounterId()));
        after.put("counter", c.counterId() == null ? null : counterNames.get(c.counterId()));
        device.assignCounter(c.counterId(), TenantContext.userId().orElse(null), clock.instant());
        Device saved = devices.saveAndFlush(device);
        audit.record(AuditEvent.of(AuditAction.UPDATE, AuditEntity.DEVICE, id, (c.counterId() == null
                ? "Took device " + device.getName() + " off its counter"
                : "Assigned device " + device.getName() + " to counter " + after.get("counter")))
                .before(before).after(after));
        return view(saved, names, counterNames);
    }

    private Map<UUID, String> branchNames(UUID tenantId) {
        return branches.branches(tenantId).stream().collect(Collectors.toMap(BranchSummary::id,
                BranchSummary::name, (a, b) -> a, LinkedHashMap::new));
    }

    private Map<UUID, String> counterNames(UUID tenantId) {
        return counters.findByTenantId(tenantId).stream()
                .collect(Collectors.toMap(Counter::getId, Counter::getName));
    }

    static MarunthagamException versionConflict() {
        return new MarunthagamException(HttpStatus.CONFLICT, "COMMON_VERSION_CONFLICT",
                "Someone else changed this just now. Reload to see the latest and try again.");
    }

    private static DeviceView view(Device d, Map<UUID, String> branchNames, Map<UUID, String> counterNames) {
        return new DeviceView(d.getId(), d.getBranchId(), branchNames.getOrDefault(d.getBranchId(), ""), d.getName(),
                d.getStatus() == Device.Status.ACTIVE, d.getCounterId(), d.getCounterId() == null ? null : counterNames.get(d.getCounterId()),
                d.getLastSyncAt(), d.getCreatedAt(), d.getVersion());
    }

    private static MarunthagamException nameTaken() {
        return new MarunthagamException(HttpStatus.CONFLICT, "SYNC_DEVICE_NAME_TAKEN",
                "This branch already has an active device with that name. Choose another name.")
                        .setProperty("field", "name");
    }

    private static MarunthagamException notFound() {
        return new MarunthagamException(HttpStatus.NOT_FOUND, "SYNC_DEVICE_NOT_FOUND", "This device doesn't exist.");
    }
}
