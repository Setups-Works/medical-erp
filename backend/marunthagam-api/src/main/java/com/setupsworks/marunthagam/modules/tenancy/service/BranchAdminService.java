package com.setupsworks.marunthagam.modules.tenancy.service;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.modules.audit.api.AuditAction;
import com.setupsworks.marunthagam.modules.audit.api.AuditEntity;
import com.setupsworks.marunthagam.modules.audit.api.AuditEvent;
import com.setupsworks.marunthagam.modules.audit.api.AuditRecorder;
import com.setupsworks.marunthagam.modules.subscription.api.EntitlementGuard;
import com.setupsworks.marunthagam.modules.tenancy.api.TenantFacade;
import com.setupsworks.marunthagam.modules.tenancy.domain.Branch;
import com.setupsworks.marunthagam.modules.tenancy.domain.Company;
import com.setupsworks.marunthagam.modules.tenancy.domain.Licence;
import com.setupsworks.marunthagam.modules.tenancy.repository.BranchCloseStore;
import com.setupsworks.marunthagam.modules.tenancy.repository.BranchRepository;
import com.setupsworks.marunthagam.modules.tenancy.repository.CompanyRepository;
import com.setupsworks.marunthagam.modules.tenancy.repository.LicenceRepository;
import com.setupsworks.marunthagam.security.PermissionChecker;
import com.setupsworks.marunthagam.security.TenantContext;

import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Branch settings (/admin/branches, PLT-03): a branch's name, code, address, contact details and its own licences, for
 * the owner after (and before) go-live. Onboarding's Branches step is the first-run path; this is the permanent one.
 * Reading needs {@code tenancy.branch.view}, changing {@code tenancy.branch.manage}; tenant from the token only.
 *
 * <p>Rules (the first two are from onboarding; the rest are the builder's, Prakalya to confirm): a branch is in its
 * firm's state (so its state follows the firm and isn't sent); the branch code is unique in the business; a branch's
 * firm and head-office flag are fixed; new branches go only to an active firm; a licence of a branch follows the
 * firm's licence rules (drug licences need a future expiry, FSSAI is 14 digits). A branch is switched off only
 * when it holds no stock and has nothing open; it then takes no new number and no stock, and its history stays. The head
 * office cannot be switched off. Not built: the IP allowlist (PLT-20) and per-branch
 * values of the business settings.
 */
@Service
public class BranchAdminService {

    public static final String VIEW = "tenancy.branch.view";
    public static final String MANAGE = "tenancy.branch.manage";

    private final BranchRepository branches;
    private final CompanyRepository companies;
    private final LicenceRepository licences;
    private final BranchCloseStore closing;
    private final TenantFacade tenants;
    private final EntitlementGuard entitlements;
    private final PermissionChecker permissions;
    private final AuditRecorder audit;
    private final Clock clock;

    private final DefaultNumberSeries defaultSeries;

    BranchAdminService(BranchRepository branches, CompanyRepository companies, LicenceRepository licences, BranchCloseStore closing,
            TenantFacade tenants, EntitlementGuard entitlements, PermissionChecker permissions, AuditRecorder audit, Clock clock,
            DefaultNumberSeries defaultSeries) {
        this.defaultSeries = defaultSeries;
        this.branches = branches;
        this.companies = companies;
        this.licences = licences;
        this.closing = closing;
        this.tenants = tenants;
        this.entitlements = entitlements;
        this.permissions = permissions;
        this.audit = audit;
        this.clock = clock;
    }

    public record BranchLicence(Licence.Kind kind, String kindLabel, String number, LocalDate validTo) {
    }

    public record BranchSettingsView(UUID id, UUID companyId, String firmName, String firmGstin, boolean headOffice,
            String name, String code, String addressLine1, String addressLine2, String pin, String city,
            String district, String stateCode, String stateName, String phone, String email,
            List<BranchLicence> licences, boolean active, Instant updatedAt, long version) {
    }

    /** API_GUIDELINES.md page envelope. */
    public record BranchPage(List<BranchSettingsView> items, int page, int size, long totalItems, int totalPages) {
    }

    public record FirmChoice(UUID id, String name, String gstin, String stateCode, String stateName, boolean active) {
    }

    public record LicenceKindChoice(Licence.Kind kind, String label, boolean expiryRequired) {
    }

    public record BranchOptions(List<FirmChoice> firms, List<LicenceKindChoice> licenceKinds) {
    }

    /** What the form sends: everything editable on a branch (its state comes from its firm). */
    public record BranchInput(String name, String code, String addressLine1, String addressLine2, String pin,
            String city, String district, String phone, String email) {
    }

    public record LicenceInput(Licence.Kind kind, String number, LocalDate validTo) {
    }

    // ---------------------------------------------------------------- reading

    @Transactional(readOnly = true)
    public BranchPage list(UUID companyId, int page, int size) {
        permissions.require(VIEW);
        UUID tenantId = TenantContext.requireTenantId();
        List<Branch> all = branches.findByTenantIdOrderByCreatedAtAsc(tenantId).stream()
                .filter(b -> companyId == null || b.getCompanyId().equals(companyId))
                .sorted(Comparator.comparing((Branch b) -> !b.isHeadOffice())).toList();
        long offset = (long) page * size; // long maths: page * size from the query string must not wrap
        List<Branch> slice = offset >= all.size() ? List.of()
                : all.subList((int) offset, (int) Math.min(all.size(), offset + size));
        Map<UUID, Company> firms = firms(tenantId);
        Map<UUID, List<Licence>> held = slice.isEmpty() ? Map.of()
                : licences.findByTenantIdAndBranchIdIn(tenantId, slice.stream().map(Branch::getId).toList()).stream()
                        .collect(Collectors.groupingBy(Licence::getBranchId));
        int totalPages = (int) (((long) all.size() + size - 1) / size);
        return new BranchPage(slice.stream().map(b -> view(b, firms, held.getOrDefault(b.getId(), List.of()))).toList(),
                page, size, all.size(), totalPages);
    }

    @Transactional(readOnly = true)
    public BranchOptions options() {
        permissions.require(VIEW);
        List<FirmChoice> firms = companies
                .findByTenantIdOrderByPrimaryDescCreatedAtAscIdAsc(TenantContext.requireTenantId()).stream()
                .map(c -> new FirmChoice(c.getId(), firmName(c), c.details().gstin(), c.getStateCode(),
                        tenants.stateName(c.getStateCode()).orElse(c.getStateCode()), c.isActive()))
                .toList();
        List<LicenceKindChoice> kinds = java.util.Arrays.stream(Licence.Kind.values())
                .map(k -> new LicenceKindChoice(k, label(k), expiryRequired(k))).toList();
        return new BranchOptions(firms, kinds);
    }

    // ---------------------------------------------------------------- writing

    @Transactional
    public BranchSettingsView create(UUID companyId, BranchInput in) {
        permissions.require(MANAGE);
        UUID tenantId = TenantContext.requireTenantId();
        Company firm = companies.findByIdAndTenantId(companyId, tenantId).orElseThrow(() -> new MarunthagamException(
                HttpStatus.BAD_REQUEST, "TENANCY_FIRM_NOT_FOUND", "Choose one of your firms.")
                .setProperty("field", "companyId"));
        if (!firm.isActive()) {
            throw new MarunthagamException(HttpStatus.CONFLICT, "TENANCY_FIRM_INACTIVE",
                    "This firm is switched off. Switch it on to add branches.");
        }
        requireCodeFree(tenantId, in.code(), null);
        entitlements.requireRoomForOneMore(EntitlementGuard.Capacity.BRANCHES, branches.countByTenantIdAndActiveTrue(tenantId));
        Instant now = clock.instant();
        boolean first = branches.findByTenantIdOrderByCreatedAtAsc(tenantId).isEmpty();
        Branch b = Branch.of(tenantId, firm.getId(), first, TenantContext.userId().orElse(null), now);
        b.update(details(in, firm.getStateCode()));
        b.setContact(in.phone(), in.email());
        save(b);
        Map<String, Object> after = values(b);
        after.put("firm", firmName(firm));
        audit.record(AuditEvent.of(AuditAction.CREATE, AuditEntity.BRANCH, b.getId(), "Added branch " + in.name())
                .after(after));
        defaultSeries.addMissing(tenantId);
        return view(b, Map.of(firm.getId(), firm), List.of());
    }

    @Transactional
    public BranchSettingsView update(UUID id, BranchInput in, long version) {
        permissions.require(MANAGE);
        UUID tenantId = TenantContext.requireTenantId();
        Branch b = find(id, tenantId);
        checkVersion(b.getVersion(), version);
        Map<UUID, Company> firms = firms(tenantId);
        Company firm = firms.get(b.getCompanyId());
        if (!in.code().equals(b.getCode())) {
            requireCodeFree(tenantId, in.code(), b.getId());
        }
        Map<String, Object> before = values(b);
        b.update(details(in, firm.getStateCode()));
        b.setContact(in.phone(), in.email());
        Map<String, Object> after = values(b);
        before.keySet().removeIf(k -> Objects.equals(before.get(k), after.get(k)));
        after.keySet().retainAll(before.keySet());
        if (!before.isEmpty()) {
            b.touched(TenantContext.userId().orElse(null), clock.instant());
            save(b);
            audit.record(AuditEvent.of(AuditAction.UPDATE, AuditEntity.BRANCH, b.getId(), "Changed branch " + in.name())
                    .before(before).after(after));
        }
        return view(b, firms, licences.findByTenantIdAndBranchId(tenantId, b.getId()));
    }

    /** Switches a branch off (nothing may be open in it) or on again (the plan must have room for it). */
    @Transactional
    public BranchSettingsView setActive(UUID id, boolean active, long version) {
        permissions.require(MANAGE);
        UUID tenantId = TenantContext.requireTenantId();
        closing.lock(tenantId, id);
        Branch b = find(id, tenantId);
        checkVersion(b.getVersion(), version);
        if (b.isActive() != active) {
            if (active) {
                entitlements.requireRoomForOneMore(EntitlementGuard.Capacity.BRANCHES, branches.countByTenantIdAndActiveTrue(tenantId));
            } else {
                if (b.isHeadOffice()) {
                    throw new MarunthagamException(HttpStatus.CONFLICT, "TENANCY_BRANCH_IS_HEAD_OFFICE",
                            "The head office can't be switched off.");
                }
                List<String> open = closing.open(tenantId, id);
                if (!open.isEmpty()) {
                    throw new MarunthagamException(HttpStatus.CONFLICT, "TENANCY_BRANCH_IN_USE",
                            "Finish or cancel these in the branch first. " + String.join(", ", open) + ".")
                            .setProperty("open", open);
                }
            }
            b.setActive(active);
            b.touched(TenantContext.userId().orElse(null), clock.instant());
            save(b);
            audit.record(AuditEvent.of(AuditAction.UPDATE, AuditEntity.BRANCH, id,
                    (active ? "Switched on branch " : "Switched off branch ") + b.details().name())
                    .before(Map.of("active", !active)).after(Map.of("active", active)));
        }
        return view(b, firms(tenantId), licences.findByTenantIdAndBranchId(tenantId, id));
    }

    /** Replaces the branch's own licences with the given set (a kind left out is removed). */
    @Transactional
    public BranchSettingsView saveLicences(UUID id, List<LicenceInput> input, long version) {
        permissions.require(MANAGE);
        UUID tenantId = TenantContext.requireTenantId();
        Branch b = find(id, tenantId);
        checkVersion(b.getVersion(), version);
        Set<Licence.Kind> seen = new HashSet<>();
        LocalDate today = LocalDate.now(clock);
        for (LicenceInput l : input) {
            if (!seen.add(l.kind())) {
                throw invalid("TENANCY_LICENCE_DUPLICATE", "Enter each kind of licence only once.");
            }
            if (expiryRequired(l.kind()) && l.validTo() == null) {
                throw invalid("TENANCY_LICENCE_EXPIRY_REQUIRED", "Enter the expiry date of the " + label(l.kind()).toLowerCase() + ".");
            }
            if (l.validTo() != null && !l.validTo().isAfter(today)) {
                throw invalid("TENANCY_LICENCE_EXPIRED", "The " + label(l.kind()).toLowerCase() + " has expired. Renew it first.");
            }
            if (l.kind() == Licence.Kind.FSSAI && !l.number().matches("[0-9]{14}")) {
                throw invalid("TENANCY_FSSAI_INVALID", "FSSAI licence number has 14 digits.");
            }
        }
        Instant now = clock.instant();
        UUID by = TenantContext.userId().orElse(null);
        List<Licence> existingRows = licences.findByTenantIdAndBranchId(tenantId, b.getId());
        Map<String, Object> before = licenceValues(existingRows);
        Map<Licence.Kind, Licence> existing = existingRows.stream()
                .collect(Collectors.toMap(Licence::getKind, Function.identity()));
        Map<Licence.Kind, LicenceInput> wanted = new EnumMap<>(Licence.Kind.class);
        input.forEach(l -> wanted.put(l.kind(), l));
        for (Licence.Kind kind : Licence.Kind.values()) {
            LicenceInput in = wanted.get(kind);
            Licence row = existing.get(kind);
            if (in == null) {
                if (row != null) {
                    licences.delete(row);
                }
                continue;
            }
            if (row == null) {
                row = Licence.ofBranch(tenantId, b.getCompanyId(), b.getId(), kind, by, now);
            }
            row.update(in.number().trim(), in.validTo());
            row.touched(by, now);
            licences.save(row);
        }
        List<Licence> savedRows = licences.findByTenantIdAndBranchId(tenantId, b.getId());
        Map<String, Object> afterValues = licenceValues(savedRows);
        if (!before.equals(afterValues)) {
            // The branch's version moves with its licences, so a stale form can't overwrite them (If-Match).
            b.touched(by, now);
            save(b);
            audit.record(AuditEvent.of(AuditAction.UPDATE, AuditEntity.LICENCE, b.getId(),
                    "Saved licences of branch " + b.details().name()).before(before).after(afterValues));
        }
        return view(b, firms(tenantId), savedRows);
    }

    // ---------------------------------------------------------------- helpers

    private void save(Branch b) {
        try {
            branches.saveAndFlush(b);
        } catch (DataIntegrityViolationException e) {
            throw codeTaken(); // another save took the same code between the check and the write (uq_branch_code)
        }
    }

    private Branch find(UUID id, UUID tenantId) {
        // 404, never 403, for another tenant's branch (MULTI_TENANCY.md: don't leak existence).
        return branches.findByIdAndTenantId(id, tenantId).orElseThrow(() -> new MarunthagamException(HttpStatus.NOT_FOUND,
                "TENANCY_BRANCH_NOT_FOUND", "This branch doesn't exist."));
    }

    private static void checkVersion(long current, long sent) {
        if (current != sent) {
            throw new MarunthagamException(HttpStatus.CONFLICT, "COMMON_VERSION_CONFLICT",
                    "Someone else changed this just now. Reload to see the latest and try again.");
        }
    }

    private void requireCodeFree(UUID tenantId, String code, UUID selfId) {
        boolean taken = branches.findByTenantIdOrderByCreatedAtAsc(tenantId).stream()
                .anyMatch(o -> o.getCode().equals(code) && !o.getId().equals(selfId));
        if (taken) {
            throw codeTaken();
        }
    }

    private static MarunthagamException codeTaken() {
        return new MarunthagamException(HttpStatus.CONFLICT, "TENANCY_BRANCH_CODE_TAKEN", "This branch code is in use.")
                .setProperty("field", "code");
    }

    private static MarunthagamException invalid(String code, String message) {
        return new MarunthagamException(HttpStatus.BAD_REQUEST, code, message);
    }

    private static Branch.Details details(BranchInput in, String stateCode) {
        return new Branch.Details(in.name(), in.code(), in.addressLine1(), in.addressLine2(), in.pin(), in.city(),
                in.district(), stateCode);
    }

    private Map<UUID, Company> firms(UUID tenantId) {
        return companies.findByTenantIdOrderByPrimaryDescCreatedAtAscIdAsc(tenantId).stream()
                .collect(Collectors.toMap(Company::getId, Function.identity()));
    }

    private static String firmName(Company c) {
        Company.Details d = c.details();
        return d.tradeName() != null && !d.tradeName().isBlank() ? d.tradeName() : d.legalName();
    }

    private static Map<String, Object> licenceValues(List<Licence> rows) {
        Map<String, Object> m = new LinkedHashMap<>();
        rows.stream().sorted(Comparator.comparing(Licence::getKind)).forEach(l -> {
            Map<String, Object> one = new LinkedHashMap<>();
            one.put("number", l.getNumber());
            one.put("validTo", l.getValidTo() == null ? null : l.getValidTo().toString());
            m.put(l.getKind().name(), one);
        });
        return m;
    }

    private static Map<String, Object> values(Branch b) {
        Branch.Details d = b.details();
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("name", d.name());
        m.put("code", d.code());
        m.put("addressLine1", d.addressLine1());
        m.put("addressLine2", d.addressLine2());
        m.put("pin", d.pin());
        m.put("city", d.city());
        m.put("district", d.district());
        m.put("stateCode", d.stateCode());
        m.put("phone", b.getPhone());
        m.put("email", b.getEmail());
        return m;
    }

    private BranchSettingsView view(Branch b, Map<UUID, Company> firms, List<Licence> held) {
        Branch.Details d = b.details();
        Company firm = firms.get(b.getCompanyId());
        List<BranchLicence> lic = held.stream().sorted(Comparator.comparing(Licence::getKind))
                .map(l -> new BranchLicence(l.getKind(), label(l.getKind()), l.getNumber(), l.getValidTo())).toList();
        return new BranchSettingsView(b.getId(), b.getCompanyId(), firm == null ? null : firmName(firm),
                firm == null ? null : firm.details().gstin(), b.isHeadOffice(), d.name(), d.code(), d.addressLine1(),
                d.addressLine2(), d.pin(), d.city(), d.district(), d.stateCode(),
                tenants.stateName(d.stateCode()).orElse(d.stateCode()), b.getPhone(), b.getEmail(), lic, b.isActive(),
                b.getUpdatedAt(), b.getVersion());
    }

    private static boolean expiryRequired(Licence.Kind kind) {
        return kind == Licence.Kind.DRUG_RETAIL || kind == Licence.Kind.DRUG_WHOLESALE;
    }

    private static String label(Licence.Kind kind) {
        return switch (kind) {
            case DRUG_RETAIL -> "Retail drug licence";
            case DRUG_WHOLESALE -> "Wholesale drug licence";
            case FSSAI -> "FSSAI licence";
            case NARCOTIC -> "Narcotic licence";
        };
    }
}
