package com.setupsworks.marunthagam.modules.tenancy.service;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.Month;
import java.time.format.TextStyle;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.stream.Collectors;

import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.modules.audit.api.AuditAction;
import com.setupsworks.marunthagam.modules.audit.api.AuditEntity;
import com.setupsworks.marunthagam.modules.audit.api.AuditEvent;
import com.setupsworks.marunthagam.modules.audit.api.AuditRecorder;
import com.setupsworks.marunthagam.modules.tenancy.api.LookupLists;
import com.setupsworks.marunthagam.modules.tenancy.api.TenantFacade;
import com.setupsworks.marunthagam.modules.tenancy.domain.Company;
import com.setupsworks.marunthagam.modules.tenancy.domain.FinancialYear;
import com.setupsworks.marunthagam.modules.tenancy.repository.BranchRepository;
import com.setupsworks.marunthagam.modules.tenancy.repository.CompanyRepository;
import com.setupsworks.marunthagam.modules.tenancy.repository.FinancialYearRepository;
import com.setupsworks.marunthagam.security.PermissionChecker;
import com.setupsworks.marunthagam.security.TenantContext;

import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Firms (/admin/firms, PLT-02): the companies of one business, each with its own GSTIN, state, books and edition. The
 * first (primary) firm comes from onboarding; this adds more and keeps them tidy after go-live. Reading needs
 * {@code tenancy.firm.view}, changing {@code tenancy.firm.manage}; the tenant comes from the token only.
 *
 * <p>Rules chosen by the builder (Prakalya to confirm): the registration (type, GSTIN, PAN, state) of the primary firm,
 * or of any firm that has a GSTIN, never changes here: a new GSTIN is a new firm; the primary firm's legal name is
 * changed under Company profile; a firm's state can't change while it has branches (a branch must be in its firm's
 * state); a firm is switched off, never deleted, and the primary firm and any firm with branches can't be; every firm
 * starts its own books (financial year and books start date) when it is added. The edition picks the menus and landing page ({@link EditionService}), nothing
 * enforces it yet (EditionGuard and LIC-05 are not built).
 */
@Service
public class FirmService {

    public static final String VIEW = "tenancy.firm.view";
    public static final String MANAGE = "tenancy.firm.manage";
    static final String EDITION_LIST = "edition";
    private static final String REGISTRATION_LIST = "registration_type";

    private final CompanyRepository companies;
    private final BranchRepository branches;
    private final FinancialYearRepository financialYears;
    private final LookupLists lookups;
    private final TenantFacade tenants;
    private final CompanyRules rules;
    private final PermissionChecker permissions;
    private final AuditRecorder audit;
    private final OnboardingProperties properties;
    private final Clock clock;

    FirmService(CompanyRepository companies, BranchRepository branches, FinancialYearRepository financialYears,
            LookupLists lookups, TenantFacade tenants, CompanyRules rules, PermissionChecker permissions,
            AuditRecorder audit, OnboardingProperties properties, Clock clock) {
        this.companies = companies;
        this.branches = branches;
        this.financialYears = financialYears;
        this.lookups = lookups;
        this.tenants = tenants;
        this.rules = rules;
        this.permissions = permissions;
        this.audit = audit;
        this.properties = properties;
        this.clock = clock;
    }

    public record FirmView(UUID id, boolean primary, boolean active, String legalName, String tradeName,
            String registrationType, String registrationTypeLabel, String gstin, String pan, String stateCode,
            String stateName, String addressLine1, String addressLine2, String pin, String city, String district,
            String phone, String email, String edition, String editionLabel, long branchCount, String financialYear,
            LocalDate booksStartDate, boolean registrationLocked, Instant updatedAt, long version) {
    }

    /** API_GUIDELINES.md page envelope (a business has a handful of firms: always one page). */
    public record FirmPage(List<FirmView> items, int page, int size, long totalItems, int totalPages) {
    }

    public record EditionChoice(String code, String label) {
    }

    public record RegistrationChoice(String code, String label, boolean gstinRequired) {
    }

    public record StateChoice(String code, String name) {
    }

    public record FirmOptions(List<RegistrationChoice> registrationTypes, List<StateChoice> states,
            List<EditionChoice> editions, int financialYearStartMonth) {
    }

    /** The values the form sends: the company details plus the edition. */
    public record FirmInput(Company.Details details, String edition) {
    }

    public record NewFirm(FirmInput firm, LocalDate financialYearStart, LocalDate booksStartDate) {
    }

    // ---------------------------------------------------------------- reading

    @Transactional(readOnly = true)
    public FirmPage list() {
        permissions.require(VIEW);
        List<FirmView> items = companies
                .findByTenantIdOrderByPrimaryDescCreatedAtAscIdAsc(TenantContext.requireTenantId()).stream()
                .map(this::view).toList();
        return new FirmPage(items, 0, Math.max(items.size(), 1), items.size(), 1);
    }

    @Transactional(readOnly = true)
    public FirmOptions options() {
        permissions.require(VIEW);
        List<RegistrationChoice> types = lookups.options(REGISTRATION_LIST).stream()
                .map(o -> new RegistrationChoice(o.code(), o.label(), rules.gstinRequired(o.code()))).toList();
        List<StateChoice> states = tenants.activeStates().stream().map(s -> new StateChoice(s.code(), s.name()))
                .toList();
        List<EditionChoice> editions = lookups.options(EDITION_LIST).stream().map(o -> new EditionChoice(o.code(), o.label()))
                .toList();
        return new FirmOptions(types, states, editions, properties.financialYearStartMonth());
    }

    // ---------------------------------------------------------------- writing

    @Transactional
    public FirmView create(NewFirm n) {
        permissions.require(MANAGE);
        UUID tenantId = TenantContext.requireTenantId();
        Company.Details d = n.firm().details();
        rules.check(d);
        requireEdition(n.firm().edition());
        requireGstinFree(tenantId, d.gstin(), null);
        LocalDate fyEnd = checkBooks(n.financialYearStart(), n.booksStartDate());
        Instant now = clock.instant();
        UUID by = TenantContext.userId().orElse(null);

        Company firm = Company.firm(tenantId, by, now);
        firm.update(d);
        firm.setEdition(n.firm().edition());
        saveCompany(firm);
        FinancialYear fy = FinancialYear.open(tenantId, firm.getId(), by, now);
        fy.update(n.financialYearStart(), fyEnd, n.booksStartDate());
        financialYears.save(fy);

        Map<String, Object> after = values(firm);
        after.put("financialYearStart", n.financialYearStart());
        after.put("booksStartDate", n.booksStartDate());
        audit.record(AuditEvent.of(AuditAction.CREATE, AuditEntity.COMPANY, firm.getId(),
                "Added firm " + d.legalName()).after(after));
        return view(firm);
    }

    @Transactional
    public FirmView update(UUID id, FirmInput input, long version) {
        permissions.require(MANAGE);
        Company firm = find(id);
        checkVersion(firm, version);
        Company.Details current = firm.details();
        // A masked PAN sent back unchanged (the person may not see it in full, PLT-36) keeps the stored one.
        Company.Details d = com.setupsworks.marunthagam.common.crypto.Masking.isMaskOf(input.details().pan(), current.pan()) ? input.details().withPan(current.pan()) : input.details();
        requireEdition(input.edition());
        if (registrationLocked(firm)) {
            // The registration is what the firm's invoices and returns stand on: a different one is a different firm.
            boolean same = Objects.equals(d.registrationType(), current.registrationType())
                    && Objects.equals(d.gstin(), current.gstin()) && Objects.equals(d.pan(), current.pan())
                    && Objects.equals(d.stateCode(), current.stateCode())
                    && (!firm.isPrimary() || Objects.equals(d.legalName(), current.legalName()));
            if (!same) {
                throw new MarunthagamException(HttpStatus.CONFLICT, "TENANCY_FIRM_REGISTRATION_LOCKED", firm.isPrimary()
                        ? "The main firm's registration and legal name are changed under Company profile."
                        : "A firm's GSTIN registration can't change. Add a new firm for the new registration.");
            }
        } else {
            rules.check(d);
            requireGstinFree(firm.getTenantId(), d.gstin(), firm.getId());
            if (!d.stateCode().equals(current.stateCode()) && branches.countByTenantIdAndCompanyId(
                    firm.getTenantId(), firm.getId()) > 0) {
                throw hasBranches("The state can't change while the firm has branches.");
            }
        }
        Map<String, Object> before = values(firm);
        firm.update(d);
        firm.setEdition(input.edition());
        Map<String, Object> after = values(firm);
        before.keySet().removeIf(k -> Objects.equals(before.get(k), after.get(k)));
        after.keySet().retainAll(before.keySet());
        if (before.isEmpty()) {
            return view(firm); // nothing changed: no new version, no audit entry
        }
        firm.touched(TenantContext.userId().orElse(null), clock.instant());
        saveCompany(firm);
        audit.record(AuditEvent.of(AuditAction.UPDATE, AuditEntity.COMPANY, firm.getId(),
                "Changed firm " + d.legalName()).before(before).after(after));
        return view(firm);
    }

    @Transactional
    public FirmView setActive(UUID id, boolean active, long version) {
        permissions.require(MANAGE);
        Company firm = find(id);
        checkVersion(firm, version);
        if (firm.isActive() == active) {
            return view(firm);
        }
        if (!active) {
            if (firm.isPrimary()) {
                throw new MarunthagamException(HttpStatus.CONFLICT, "TENANCY_FIRM_PRIMARY",
                        "The main firm can't be switched off.");
            }
            if (branches.countByTenantIdAndCompanyId(firm.getTenantId(), firm.getId()) > 0) {
                throw hasBranches("This firm still has branches, so it can't be switched off.");
            }
        }
        firm.setActive(active);
        firm.touched(TenantContext.userId().orElse(null), clock.instant());
        saveCompany(firm);
        String name = firm.details().legalName();
        audit.record(AuditEvent.of(active ? AuditAction.REACTIVATE : AuditAction.DEACTIVATE, AuditEntity.COMPANY,
                firm.getId(), (active ? "Switched on firm " : "Switched off firm ") + name)
                .before(Map.of("active", !active)).after(Map.of("active", active)));
        return view(firm);
    }

    // ---------------------------------------------------------------- helpers

    private void saveCompany(Company firm) {
        try {
            companies.saveAndFlush(firm);
        } catch (DataIntegrityViolationException e) {
            // Another save took the same GSTIN between the check and the write (ux_company_gstin).
            throw gstinTaken();
        }
    }

    private Company find(UUID id) {
        // 404, never 403, for another tenant's firm (MULTI_TENANCY.md: don't leak existence).
        return companies.findByIdAndTenantId(id, TenantContext.requireTenantId()).orElseThrow(
                () -> new MarunthagamException(HttpStatus.NOT_FOUND, "TENANCY_FIRM_NOT_FOUND", "This firm doesn't exist."));
    }

    private static void checkVersion(Company firm, long version) {
        if (firm.getVersion() != version) {
            throw new MarunthagamException(HttpStatus.CONFLICT, "COMMON_VERSION_CONFLICT",
                    "Someone else changed this just now. Reload to see the latest and try again.");
        }
    }

    private void requireEdition(String edition) {
        if (edition == null || !lookups.contains(EDITION_LIST, edition)) {
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "TENANCY_OPTION_INVALID",
                    "Choose Retail, Wholesale or both.").setProperty("field", "edition");
        }
    }

    private void requireGstinFree(UUID tenantId, String gstin, UUID selfId) {
        if (gstin != null && companies.findFirstByTenantIdAndGstin(tenantId, gstin)
                .filter(other -> !other.getId().equals(selfId)).isPresent()) {
            throw gstinTaken();
        }
    }

    /** Same year rules as onboarding's Books step: starts on the configured month's 1st; books start inside it. */
    private LocalDate checkBooks(LocalDate start, LocalDate booksStart) {
        int month = properties.financialYearStartMonth();
        if (start.getDayOfMonth() != 1 || start.getMonthValue() != month) {
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "TENANCY_FY_START_INVALID", "The financial year starts on 1 "
                    + Month.of(month).getDisplayName(TextStyle.FULL, Locale.ENGLISH) + ".")
                    .setProperty("field", "financialYearStart");
        }
        LocalDate end = start.plusYears(1).minusDays(1);
        if (booksStart.isBefore(start) || booksStart.isAfter(end)) {
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "TENANCY_BOOKS_START_OUTSIDE_FY",
                    "The books start date must be inside the financial year.").setProperty("field", "booksStartDate");
        }
        return end;
    }

    private static boolean registrationLocked(Company firm) {
        return firm.isPrimary() || firm.details().gstin() != null;
    }

    private static MarunthagamException gstinTaken() {
        return new MarunthagamException(HttpStatus.CONFLICT, "TENANCY_FIRM_GSTIN_TAKEN",
                "Another firm of this business already has this GSTIN.").setProperty("field", "gstin");
    }

    private static MarunthagamException hasBranches(String message) {
        return new MarunthagamException(HttpStatus.CONFLICT, "TENANCY_FIRM_HAS_BRANCHES", message);
    }

    /** What the audit entry stores: the form's values (contact details are masked by the audit module). */
    private static Map<String, Object> values(Company firm) {
        Company.Details d = firm.details();
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("legalName", d.legalName());
        m.put("tradeName", d.tradeName());
        m.put("registrationType", d.registrationType());
        m.put("gstin", d.gstin());
        m.put("pan", d.pan());
        m.put("addressLine1", d.addressLine1());
        m.put("addressLine2", d.addressLine2());
        m.put("pin", d.pin());
        m.put("city", d.city());
        m.put("district", d.district());
        m.put("stateCode", d.stateCode());
        m.put("phone", d.phone());
        m.put("email", d.email());
        m.put("edition", firm.getEdition());
        return m;
    }

    private FirmView view(Company c) {
        Company.Details d = c.details();
        Map<String, String> typeLabels = labels(REGISTRATION_LIST);
        Map<String, String> editionLabels = labels(EDITION_LIST);
        FinancialYear fy = financialYears.findFirstByTenantIdAndCompanyIdOrderByStartDateDesc(c.getTenantId(), c.getId())
                .orElse(null);
        return new FirmView(c.getId(), c.isPrimary(), c.isActive(), d.legalName(), d.tradeName(), d.registrationType(),
                typeLabels.getOrDefault(d.registrationType(), d.registrationType()), d.gstin(), permissions.has(com.setupsworks.marunthagam.common.crypto.Masking.PERMISSION) ? d.pan() : com.setupsworks.marunthagam.common.crypto.Masking.tail(d.pan()), d.stateCode(),
                tenants.stateName(d.stateCode()).orElse(d.stateCode()), d.addressLine1(), d.addressLine2(), d.pin(),
                d.city(), d.district(), d.phone(), d.email(), c.getEdition(),
                editionLabels.getOrDefault(c.getEdition(), c.getEdition()),
                branches.countByTenantIdAndCompanyId(c.getTenantId(), c.getId()),
                fy == null ? null : fyLabel(fy.getStartDate(), fy.getEndDate()),
                fy == null ? null : fy.getBooksStartDate(), registrationLocked(c), c.getUpdatedAt(), c.getVersion());
    }

    private Map<String, String> labels(String list) {
        return lookups.options(list).stream()
                .collect(Collectors.toMap(LookupLists.LookupItem::code, LookupLists.LookupItem::label));
    }

    /** "2026-27" for a year that starts in 2026 and ends in 2027. */
    private static String fyLabel(LocalDate start, LocalDate end) {
        return start.getYear() + "-" + String.format("%02d", end.getYear() % 100);
    }
}
