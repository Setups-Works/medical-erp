package com.setupsworks.marunthagam.modules.sync.service;

import java.time.Clock;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.stream.Collectors;

import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.modules.audit.api.AuditAction;
import com.setupsworks.marunthagam.modules.audit.api.AuditEntity;
import com.setupsworks.marunthagam.modules.audit.api.AuditEvent;
import com.setupsworks.marunthagam.modules.audit.api.AuditRecorder;
import com.setupsworks.marunthagam.modules.sync.domain.Counter;
import com.setupsworks.marunthagam.modules.sync.domain.Device;
import com.setupsworks.marunthagam.modules.sync.domain.PosLineColumn;
import com.setupsworks.marunthagam.modules.sync.domain.PrinterProfile;
import com.setupsworks.marunthagam.modules.sync.repository.CounterRepository;
import com.setupsworks.marunthagam.modules.sync.repository.DeviceRepository;
import com.setupsworks.marunthagam.modules.sync.repository.PrinterProfileRepository;
import com.setupsworks.marunthagam.modules.tenancy.api.BranchDirectory;
import com.setupsworks.marunthagam.modules.tenancy.api.BranchDirectory.BranchSummary;
import com.setupsworks.marunthagam.security.PermissionChecker;
import com.setupsworks.marunthagam.security.TenantContext;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Counters of a branch (DSK-03). Reads need {@code sync.device.view} or {@code sales.invoice.view}; writes need
 * {@code sync.device.manage}. A name is unique among a branch's active counters, ignoring case; the default printer
 * profile is optional and must be an active profile of the same branch; a counter is made inactive, never deleted,
 * and can't be made inactive while an active device is assigned to it; the branch is fixed.
 */
@Service
public class CounterService {

    private final CounterRepository counters;
    private final PrinterProfileRepository profiles;
    private final DeviceRepository devices;
    private final BranchDirectory branches;
    private final PermissionChecker permissions;
    private final AuditRecorder audit;
    private final Clock clock;

    CounterService(CounterRepository counters, PrinterProfileRepository profiles, DeviceRepository devices,
            BranchDirectory branches, PermissionChecker permissions, AuditRecorder audit, Clock clock) {
        this.counters = counters;
        this.profiles = profiles;
        this.devices = devices;
        this.branches = branches;
        this.permissions = permissions;
        this.audit = audit;
        this.clock = clock;
    }

    public record CounterView(UUID id, UUID branchId, String branchName, String name, UUID printerProfileId,
            String printerProfileName, boolean hasCashDrawer, List<PosLineColumn> visibleLineColumns, boolean active,
            Instant createdAt, long version) {
    }

    /** API_GUIDELINES.md page envelope. */
    public record CounterPage(List<CounterView> items, int page, int size, long totalItems, int totalPages) {
    }

    public record NewCounter(UUID branchId, String name, UUID printerProfileId, boolean hasCashDrawer,
            List<PosLineColumn> visibleLineColumns) {
    }

    public record CounterChange(String name, UUID printerProfileId, boolean hasCashDrawer, boolean active,
            List<PosLineColumn> visibleLineColumns, long version) {
    }

    @Transactional(readOnly = true)
    public CounterPage list(UUID branchId, Boolean active, int page, int size) {
        if (!permissions.has(DeviceService.VIEW)) {
            permissions.require("sales.invoice.view");
        }
        UUID tenantId = TenantContext.requireTenantId();
        Specification<Counter> spec = (r, q, cb) -> cb.equal(r.get("tenantId"), tenantId);
        if (branchId != null) {
            spec = spec.and((r, q, cb) -> cb.equal(r.get("branchId"), branchId));
        }
        if (active != null) {
            spec = spec.and((r, q, cb) -> cb.equal(r.get("active"), active));
        }
        Page<Counter> rows = counters.findAll(spec, PageRequest.of(page, size, Sort.by("name").and(Sort.by("id"))));
        Map<UUID, String> names = branchNames(tenantId);
        Map<UUID, String> profileNames = profileNames(tenantId);
        return new CounterPage(rows.getContent().stream().map(c -> view(c, names, profileNames)).toList(), page, size,
                rows.getTotalElements(), rows.getTotalPages());
    }

    @Transactional
    public CounterView create(NewCounter c) {
        permissions.require(DeviceService.MANAGE);
        UUID tenantId = TenantContext.requireTenantId();
        Map<UUID, String> names = branchNames(tenantId);
        if (!names.containsKey(c.branchId())) {
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "SYNC_DEVICE_BRANCH_INVALID",
                    "Choose one of your branches.").setProperty("field", "branchId");
        }
        String name = c.name().strip();
        if (c.printerProfileId() != null) {
            checkProfile(tenantId, c.branchId(), c.printerProfileId());
        }
        if (counters.existsByTenantIdAndBranchIdAndActiveTrueAndNameIgnoreCase(tenantId, c.branchId(), name)) {
            throw nameTaken();
        }
        int visibleLineColumns = columnMask(c.visibleLineColumns(), PosLineColumn.allMask());
        Counter counter = counters.saveAndFlush(new Counter(tenantId, c.branchId(), name, c.printerProfileId(),
                c.hasCashDrawer(), visibleLineColumns, TenantContext.userId().orElse(null), clock.instant()));
        Map<UUID, String> profileNames = profileNames(tenantId);
        Map<String, Object> after = values(counter, profileNames);
        after.put("branch", names.get(c.branchId()));
        audit.record(AuditEvent.of(AuditAction.CREATE, AuditEntity.COUNTER, counter.getId(),
                "Added counter " + name + " at " + names.get(c.branchId())).after(after));
        return view(counter, names, profileNames);
    }

    @Transactional
    public CounterView update(UUID id, CounterChange c) {
        permissions.require(DeviceService.MANAGE);
        UUID tenantId = TenantContext.requireTenantId();
        Counter counter = counters.lockByIdAndTenantId(id, tenantId).orElseThrow(CounterService::notFound);
        if (counter.getVersion() != c.version()) {
            throw DeviceService.versionConflict();
        }
        Map<UUID, String> names = branchNames(tenantId);
        Map<UUID, String> profileNames = profileNames(tenantId);
        String name = c.name().strip();
        int visibleLineColumns = columnMask(c.visibleLineColumns(), counter.getVisibleLineColumns());
        Map<String, Object> before = values(counter, profileNames);
        Map<String, Object> after = new LinkedHashMap<>();
        after.put("name", name);
        after.put("printerProfile", c.printerProfileId() == null ? null : profileNames.get(c.printerProfileId()));
        after.put("hasCashDrawer", c.hasCashDrawer());
        after.put("visibleLineColumns", PosLineColumn.fromMask(visibleLineColumns));
        after.put("active", c.active());
        boolean sameProfile = Objects.equals(counter.getPrinterProfileId(), c.printerProfileId());
        if (sameProfile && before.equals(after)) {
            return view(counter, names, profileNames); // nothing changed: no new version, no audit entry
        }
        // A new link must be an active profile of the branch; so must the link of a counter being made active again.
        if (c.printerProfileId() != null && (!sameProfile || (c.active() && !counter.isActive()))) {
            checkProfile(tenantId, counter.getBranchId(), c.printerProfileId());
        }
        if (c.active() && counters.existsByTenantIdAndBranchIdAndActiveTrueAndNameIgnoreCaseAndIdNot(tenantId,
                counter.getBranchId(), name, id)) {
            throw nameTaken();
        }
        boolean deactivated = counter.isActive() && !c.active();
        if (deactivated && devices.existsByTenantIdAndCounterIdAndStatus(tenantId, id, Device.Status.ACTIVE)) {
            throw new MarunthagamException(HttpStatus.CONFLICT, "SYNC_COUNTER_IN_USE",
                    "An active device is assigned to this counter. Move or retire that device first.");
        }
        counter.change(name, c.printerProfileId(), c.hasCashDrawer(), visibleLineColumns, c.active(),
                TenantContext.userId().orElse(null), clock.instant());
        Counter saved = counters.saveAndFlush(counter);
        audit.record(AuditEvent.of(deactivated ? AuditAction.DEACTIVATE : AuditAction.UPDATE, AuditEntity.COUNTER, id,
                (deactivated ? "Made counter inactive: " : "Changed counter ") + name).before(before).after(after));
        return view(saved, names, profileNames);
    }

    /** The profile must exist for this tenant, belong to the counter's branch and be active (row-locked). */
    private void checkProfile(UUID tenantId, UUID branchId, UUID profileId) {
        PrinterProfile profile = profiles.lockByIdAndTenantId(profileId, tenantId).orElse(null);
        if (profile == null || !profile.getBranchId().equals(branchId)) {
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "SYNC_PRINTER_PROFILE_INVALID",
                    "Choose a printer profile of this branch.").setProperty("field", "printerProfileId");
        }
        if (!profile.isActive()) {
            throw profileInactive();
        }
    }

    private static MarunthagamException profileInactive() {
        return new MarunthagamException(HttpStatus.CONFLICT, "SYNC_COUNTER_PRINTER_INACTIVE",
                "That printer profile is inactive. Choose an active one or make it active first.")
                        .setProperty("field", "printerProfileId");
    }

    private Map<UUID, String> branchNames(UUID tenantId) {
        return branches.branches(tenantId).stream().collect(Collectors.toMap(BranchSummary::id,
                BranchSummary::name, (a, b) -> a, LinkedHashMap::new));
    }

    private Map<UUID, String> profileNames(UUID tenantId) {
        return profiles.findByTenantId(tenantId).stream()
                .collect(Collectors.toMap(PrinterProfile::getId, PrinterProfile::getName));
    }

    private static Map<String, Object> values(Counter c, Map<UUID, String> profileNames) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("name", c.getName());
        m.put("printerProfile", c.getPrinterProfileId() == null ? null : profileNames.get(c.getPrinterProfileId()));
        m.put("hasCashDrawer", c.isHasCashDrawer());
        m.put("visibleLineColumns", PosLineColumn.fromMask(c.getVisibleLineColumns()));
        m.put("active", c.isActive());
        return m;
    }

    private static int columnMask(List<PosLineColumn> columns, int fallback) {
        try {
            return columns == null ? fallback : PosLineColumn.mask(columns);
        } catch (IllegalArgumentException ex) {
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "SYNC_COUNTER_COLUMNS_INVALID",
                    "Choose each optional POS column at most once.").setProperty("field", "visibleLineColumns");
        }
    }

    private static CounterView view(Counter c, Map<UUID, String> branchNames, Map<UUID, String> profileNames) {
        return new CounterView(c.getId(), c.getBranchId(), branchNames.getOrDefault(c.getBranchId(), ""), c.getName(),
                c.getPrinterProfileId(), c.getPrinterProfileId() == null ? null
                        : profileNames.get(c.getPrinterProfileId()),
                c.isHasCashDrawer(), PosLineColumn.fromMask(c.getVisibleLineColumns()), c.isActive(),
                c.getCreatedAt(), c.getVersion());
    }

    private static MarunthagamException nameTaken() {
        return new MarunthagamException(HttpStatus.CONFLICT, "SYNC_COUNTER_NAME_TAKEN",
                "This branch already has an active counter with that name. Choose another name.")
                        .setProperty("field", "name");
    }

    private static MarunthagamException notFound() {
        return new MarunthagamException(HttpStatus.NOT_FOUND, "SYNC_COUNTER_NOT_FOUND", "This counter doesn't exist.");
    }
}
