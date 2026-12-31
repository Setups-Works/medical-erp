package com.setupsworks.marunthagam.modules.sync.service;

import java.time.Clock;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;

import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.modules.audit.api.AuditAction;
import com.setupsworks.marunthagam.modules.audit.api.AuditEntity;
import com.setupsworks.marunthagam.modules.audit.api.AuditEvent;
import com.setupsworks.marunthagam.modules.audit.api.AuditRecorder;
import com.setupsworks.marunthagam.modules.sync.domain.PrinterProfile;
import com.setupsworks.marunthagam.modules.sync.repository.CounterRepository;
import com.setupsworks.marunthagam.modules.sync.repository.PrinterProfileRepository;
import com.setupsworks.marunthagam.modules.tenancy.api.BranchDirectory;
import com.setupsworks.marunthagam.modules.tenancy.api.BranchDirectory.BranchSummary;
import com.setupsworks.marunthagam.modules.tenancy.api.LookupLists;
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
 * Printer profiles of a branch (DSK-03). Reads need {@code sync.device.view}, writes {@code sync.device.manage}.
 * Rules (this task's own, Prakalya to confirm): a name is unique among a branch's active profiles, ignoring case;
 * paper size is an option of the platform list {@code paper_size}; copies are 1 to the configured maximum; a profile
 * is made inactive, never deleted, and can't be made inactive while an active counter uses it; the branch is fixed.
 */
@Service
public class PrinterProfileService {

    public static final String PAPER_SIZE_LIST = "paper_size";

    private final PrinterProfileRepository profiles;
    private final CounterRepository counters;
    private final BranchDirectory branches;
    private final LookupLists lookups;
    private final SyncProperties properties;
    private final PermissionChecker permissions;
    private final AuditRecorder audit;
    private final Clock clock;

    PrinterProfileService(PrinterProfileRepository profiles, CounterRepository counters, BranchDirectory branches,
            LookupLists lookups, SyncProperties properties, PermissionChecker permissions, AuditRecorder audit,
            Clock clock) {
        this.profiles = profiles;
        this.counters = counters;
        this.branches = branches;
        this.lookups = lookups;
        this.properties = properties;
        this.permissions = permissions;
        this.audit = audit;
        this.clock = clock;
    }

    public record PrinterProfileView(UUID id, UUID branchId, String branchName, String name, String paperSize,
            String paperSizeLabel, int copies, boolean autoCut, boolean active, Instant createdAt, long version) {
    }

    /** API_GUIDELINES.md page envelope. */
    public record PrinterProfilePage(List<PrinterProfileView> items, int page, int size, long totalItems,
            int totalPages) {
    }

    public record NewPrinterProfile(UUID branchId, String name, String paperSize, int copies, boolean autoCut) {
    }

    public record PrinterProfileChange(String name, String paperSize, int copies, boolean autoCut, boolean active,
            long version) {
    }

    @Transactional(readOnly = true)
    public PrinterProfilePage list(UUID branchId, Boolean active, int page, int size) {
        permissions.require(DeviceService.VIEW);
        UUID tenantId = TenantContext.requireTenantId();
        Specification<PrinterProfile> spec = (r, q, cb) -> cb.equal(r.get("tenantId"), tenantId);
        if (branchId != null) {
            spec = spec.and((r, q, cb) -> cb.equal(r.get("branchId"), branchId));
        }
        if (active != null) {
            spec = spec.and((r, q, cb) -> cb.equal(r.get("active"), active));
        }
        Page<PrinterProfile> rows = profiles.findAll(spec,
                PageRequest.of(page, size, Sort.by("name").and(Sort.by("id"))));
        Map<UUID, String> names = branchNames(tenantId);
        Map<String, String> papers = paperLabels();
        return new PrinterProfilePage(rows.getContent().stream().map(p -> view(p, names, papers)).toList(), page, size,
                rows.getTotalElements(), rows.getTotalPages());
    }

    @Transactional
    public PrinterProfileView create(NewPrinterProfile c) {
        permissions.require(DeviceService.MANAGE);
        UUID tenantId = TenantContext.requireTenantId();
        Map<UUID, String> names = branchNames(tenantId);
        if (!names.containsKey(c.branchId())) {
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "SYNC_DEVICE_BRANCH_INVALID",
                    "Choose one of your branches.").setProperty("field", "branchId");
        }
        String name = c.name().strip();
        checkValues(c.paperSize(), c.copies());
        if (profiles.existsByTenantIdAndBranchIdAndActiveTrueAndNameIgnoreCase(tenantId, c.branchId(), name)) {
            throw nameTaken();
        }
        UUID by = TenantContext.userId().orElse(null);
        PrinterProfile profile = profiles.saveAndFlush(new PrinterProfile(tenantId, c.branchId(), name,
                c.paperSize(), c.copies(), c.autoCut(), by, clock.instant()));
        Map<String, Object> after = values(profile);
        after.put("branch", names.get(c.branchId()));
        audit.record(AuditEvent.of(AuditAction.CREATE, AuditEntity.PRINTER_PROFILE, profile.getId(),
                "Added printer profile " + name + " at " + names.get(c.branchId())).after(after));
        return view(profile, names, paperLabels());
    }

    @Transactional
    public PrinterProfileView update(UUID id, PrinterProfileChange c) {
        permissions.require(DeviceService.MANAGE);
        UUID tenantId = TenantContext.requireTenantId();
        PrinterProfile profile = profiles.lockByIdAndTenantId(id, tenantId).orElseThrow(PrinterProfileService::notFound);
        if (profile.getVersion() != c.version()) {
            throw DeviceService.versionConflict();
        }
        Map<UUID, String> names = branchNames(tenantId);
        String name = c.name().strip();
        checkValues(c.paperSize(), c.copies());
        Map<String, Object> before = values(profile);
        Map<String, Object> after = new LinkedHashMap<>();
        after.put("name", name);
        after.put("paperSize", c.paperSize());
        after.put("copies", c.copies());
        after.put("autoCut", c.autoCut());
        after.put("active", c.active());
        if (before.equals(after)) {
            return view(profile, names, paperLabels()); // nothing changed: no new version, no audit entry
        }
        if (c.active() && profiles.existsByTenantIdAndBranchIdAndActiveTrueAndNameIgnoreCaseAndIdNot(tenantId,
                profile.getBranchId(), name, id)) {
            throw nameTaken();
        }
        boolean deactivated = profile.isActive() && !c.active();
        if (deactivated && counters.existsByTenantIdAndPrinterProfileIdAndActiveTrue(tenantId, id)) {
            throw new MarunthagamException(HttpStatus.CONFLICT, "SYNC_PRINTER_PROFILE_IN_USE",
                    "An active counter still prints with this profile. Change that counter's printer first.");
        }
        profile.change(name, c.paperSize(), c.copies(), c.autoCut(), c.active(), TenantContext.userId().orElse(null),
                clock.instant());
        PrinterProfile saved = profiles.saveAndFlush(profile);
        audit.record(AuditEvent.of(deactivated ? AuditAction.DEACTIVATE : AuditAction.UPDATE,
                AuditEntity.PRINTER_PROFILE, id, (deactivated ? "Made printer profile inactive: " : "Changed printer profile ")
                        + name).before(before).after(after));
        return view(saved, names, paperLabels());
    }

    private void checkValues(String paperSize, int copies) {
        if (!lookups.contains(PAPER_SIZE_LIST, paperSize)) {
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "SYNC_PRINTER_PAPER_SIZE_INVALID",
                    "Choose one of the listed paper sizes.").setProperty("field", "paperSize");
        }
        if (copies < 1 || copies > properties.printerMaxCopies()) {
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "SYNC_PRINTER_COPIES_INVALID",
                    "Copies must be between 1 and " + properties.printerMaxCopies() + ".").setProperty("field", "copies");
        }
    }

    private Map<UUID, String> branchNames(UUID tenantId) {
        return branches.branches(tenantId).stream().collect(Collectors.toMap(BranchSummary::id,
                BranchSummary::name, (a, b) -> a, LinkedHashMap::new));
    }

    private Map<String, String> paperLabels() {
        return lookups.options(PAPER_SIZE_LIST).stream()
                .collect(Collectors.toMap(LookupLists.LookupItem::code, LookupLists.LookupItem::label));
    }

    private static Map<String, Object> values(PrinterProfile p) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("name", p.getName());
        m.put("paperSize", p.getPaperSize());
        m.put("copies", p.getCopies());
        m.put("autoCut", p.isAutoCut());
        m.put("active", p.isActive());
        return m;
    }

    private static PrinterProfileView view(PrinterProfile p, Map<UUID, String> branchNames,
            Map<String, String> paperLabels) {
        return new PrinterProfileView(p.getId(), p.getBranchId(), branchNames.getOrDefault(p.getBranchId(), ""),
                p.getName(), p.getPaperSize(), paperLabels.getOrDefault(p.getPaperSize(), p.getPaperSize()),
                p.getCopies(), p.isAutoCut(), p.isActive(), p.getCreatedAt(), p.getVersion());
    }

    private static MarunthagamException nameTaken() {
        return new MarunthagamException(HttpStatus.CONFLICT, "SYNC_PRINTER_PROFILE_NAME_TAKEN",
                "This branch already has an active printer profile with that name. Choose another name.")
                        .setProperty("field", "name");
    }

    private static MarunthagamException notFound() {
        return new MarunthagamException(HttpStatus.NOT_FOUND, "SYNC_PRINTER_PROFILE_NOT_FOUND",
                "This printer profile doesn't exist.");
    }
}
