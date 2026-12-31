package com.setupsworks.marunthagam.modules.tenancy.service;

import java.time.Clock;
import java.time.Instant;
import java.util.LinkedHashMap;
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
import com.setupsworks.marunthagam.modules.tenancy.domain.Tenant;
import com.setupsworks.marunthagam.modules.tenancy.repository.CompanyRepository;
import com.setupsworks.marunthagam.modules.tenancy.repository.TenantRepository;
import com.setupsworks.marunthagam.security.PermissionChecker;
import com.setupsworks.marunthagam.security.TenantContext;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Company profile (/admin/company, PLT-01 / PLT-02): the business's own name and business profile (tenant) and the
 * main firm's legal name, address and contact, changed after set-up (onboarding refuses changes once the business is
 * live). Reading needs {@code tenancy.company.view}, changing {@code tenancy.company.manage}; the tenant comes from
 * the token only.
 *
 * <p>Rules chosen by the builder (Prakalya to confirm): the main firm's registration (type, GSTIN, PAN, state) is shown
 * but never changes here, because every posted invoice stands on it (a new GSTIN is a new firm, see Firms); the
 * business profile values are codes from the same platform lists as onboarding; one If-Match version covers both rows
 * (tenant version + main firm version, each only ever goes up, so any change to either changes the sum).
 */
@Service
public class CompanyProfileService {

    public static final String VIEW = "tenancy.company.view";
    public static final String MANAGE = "tenancy.company.manage";

    private static final String[] LISTS = {"business_type", "branch_count", "catalogue_size", "current_software",
            "language"};

    private final TenantRepository tenants;
    private final CompanyRepository companies;
    private final LookupLists lookups;
    private final TenantFacade tenantFacade;
    private final PermissionChecker permissions;
    private final AuditRecorder audit;
    private final Clock clock;
    private final EditionService editions;

    CompanyProfileService(TenantRepository tenants, CompanyRepository companies, LookupLists lookups,
            TenantFacade tenantFacade, PermissionChecker permissions, AuditRecorder audit, Clock clock,
            EditionService editions) {
        this.tenants = tenants;
        this.companies = companies;
        this.lookups = lookups;
        this.tenantFacade = tenantFacade;
        this.permissions = permissions;
        this.audit = audit;
        this.clock = clock;
        this.editions = editions;
    }

    public record ProfileChoice(String code, String label) {
    }

    /** What the form shows: editable values, the locked registration, and the choices for the lists. */
    public record CompanyProfileView(String businessName, String businessCode, String businessType, String branchCount,
            String catalogueSize, String currentSoftware, String language, boolean live, java.time.LocalDate goLiveDate,
            UUID firmId, String legalName, String tradeName, String registrationType, String registrationTypeLabel,
            String gstin, String pan, String stateCode, String stateName, String addressLine1, String addressLine2,
            String pin, String city, String district, String phone, String email, Instant updatedAt, long version) {
    }

    public record CompanyProfileOptions(java.util.List<ProfileChoice> businessTypes, java.util.List<ProfileChoice> branchCounts,
            java.util.List<ProfileChoice> catalogueSizes, java.util.List<ProfileChoice> currentSoftware,
            java.util.List<ProfileChoice> languages) {
    }

    /** The values the form sends. Phone is already "+91…", e-mail lower-case, blanks null. */
    public record CompanyProfileInput(String businessName, Tenant.BusinessProfile business, String legalName,
            String tradeName, String addressLine1, String addressLine2, String pin, String city, String district,
            String phone, String email) {
    }

    @Transactional(readOnly = true)
    public CompanyProfileView get() {
        permissions.require(VIEW);
        UUID tenantId = TenantContext.requireTenantId();
        return view(tenant(tenantId), primary(tenantId));
    }

    @Transactional(readOnly = true)
    public CompanyProfileOptions options() {
        permissions.require(VIEW);
        return new CompanyProfileOptions(choices(LISTS[0]), choices(LISTS[1]), choices(LISTS[2]), choices(LISTS[3]),
                choices(LISTS[4]));
    }

    @Transactional
    public CompanyProfileView update(CompanyProfileInput in, long version) {
        permissions.require(MANAGE);
        UUID tenantId = TenantContext.requireTenantId();
        Tenant tenant = tenant(tenantId);
        Company firm = primary(tenantId);
        if (tenant.getVersion() + firm.getVersion() != version) {
            throw new MarunthagamException(HttpStatus.CONFLICT, "COMMON_VERSION_CONFLICT",
                    "Someone else changed this just now. Reload to see the latest and try again.");
        }
        Tenant.BusinessProfile b = in.business();
        requireOption(LISTS[0], b.businessType(), "businessType");
        requireOption(LISTS[1], b.branchCount(), "branchCount");
        requireOption(LISTS[2], b.catalogueSize(), "catalogueSize");
        requireOption(LISTS[3], b.currentSoftware(), "currentSoftware");
        requireOption(LISTS[4], b.language(), "language");

        Instant now = clock.instant();
        UUID by = TenantContext.userId().orElse(null);

        Map<String, Object> tBefore = tenantValues(tenant.getName(), tenant.businessProfile());
        Map<String, Object> tAfter = tenantValues(in.businessName(), b);
        if (diff(tBefore, tAfter)) {
            // Only touch the row when something changed: a no-op save keeps the version and writes no audit entry.
            if (!java.util.Objects.equals(tenant.getBusinessType(), b.businessType())) {
                // A retailer who becomes a distributor (or the reverse) gets the menus of the new type.
                String edition = editions.forBusinessType(b.businessType());
                tBefore.put("edition", firm.getEdition());
                tAfter.put("edition", edition);
                firm.setEdition(edition);
                firm.touched(by, now);
            }
            tenant.rename(in.businessName(), now);
            tenant.updateBusinessProfile(b, now);
            tenants.saveAndFlush(tenant);
            audit.record(AuditEvent.of(AuditAction.UPDATE, AuditEntity.BUSINESS, tenantId,
                    "Changed the company profile").before(tBefore).after(tAfter));
        }

        Company.Details cur = firm.details();
        Company.Details next = new Company.Details(cur.registrationType(), cur.gstin(), in.legalName(),
                in.tradeName(), cur.pan(), in.addressLine1(), in.addressLine2(), in.pin(), in.city(), in.district(),
                cur.stateCode(), in.phone(), in.email());
        Map<String, Object> cBefore = firmValues(cur);
        Map<String, Object> cAfter = firmValues(next);
        if (diff(cBefore, cAfter)) {
            firm.update(next);
            firm.touched(by, now);
            companies.saveAndFlush(firm);
            audit.record(AuditEvent.of(AuditAction.UPDATE, AuditEntity.COMPANY, firm.getId(),
                    "Changed the main firm's details").before(cBefore).after(cAfter));
        }
        return view(tenant, firm);
    }

    // ---------------------------------------------------------------- helpers

    /** Keeps only the keys whose value changed in both maps; true when anything changed. */
    private static boolean diff(Map<String, Object> before, Map<String, Object> after) {
        before.keySet().removeIf(k -> Objects.equals(before.get(k), after.get(k)));
        after.keySet().retainAll(before.keySet());
        return !before.isEmpty();
    }

    private Tenant tenant(UUID tenantId) {
        // 404 for a missing row, never a hint about other tenants (MULTI_TENANCY.md).
        return tenants.findById(tenantId).orElseThrow(() -> new MarunthagamException(HttpStatus.NOT_FOUND,
                "TENANCY_TENANT_NOT_FOUND", "Business not found."));
    }

    private Company primary(UUID tenantId) {
        return companies.findFirstByTenantIdAndPrimaryTrue(tenantId).orElseThrow(() -> new MarunthagamException(
                HttpStatus.NOT_FOUND, "TENANCY_COMPANY_NOT_FOUND", "Finish setting up your company first."));
    }

    private void requireOption(String list, String code, String field) {
        if (code == null || !lookups.contains(list, code)) {
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "TENANCY_OPTION_INVALID",
                    "Choose a valid value for " + field + ".").setProperty("field", field);
        }
    }

    private java.util.List<ProfileChoice> choices(String list) {
        return lookups.options(list).stream().map(o -> new ProfileChoice(o.code(), o.label())).toList();
    }

    private static Map<String, Object> tenantValues(String name, Tenant.BusinessProfile b) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("businessName", name);
        m.put("businessType", b.businessType());
        m.put("branchCount", b.branchCount());
        m.put("catalogueSize", b.catalogueSize());
        m.put("currentSoftware", b.currentSoftware());
        m.put("language", b.language());
        return m;
    }

    private static Map<String, Object> firmValues(Company.Details d) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("legalName", d.legalName());
        m.put("tradeName", d.tradeName());
        m.put("addressLine1", d.addressLine1());
        m.put("addressLine2", d.addressLine2());
        m.put("pin", d.pin());
        m.put("city", d.city());
        m.put("district", d.district());
        m.put("phone", d.phone());
        m.put("email", d.email());
        return m;
    }

    private CompanyProfileView view(Tenant t, Company c) {
        Company.Details d = c.details();
        Map<String, String> typeLabels = lookups.options("registration_type").stream()
                .collect(Collectors.toMap(LookupLists.LookupItem::code, LookupLists.LookupItem::label));
        Tenant.BusinessProfile b = t.businessProfile();
        return new CompanyProfileView(t.getName(), t.getCode(), b.businessType(), b.branchCount(), b.catalogueSize(),
                b.currentSoftware(), b.language(), t.isLive(), t.getGoLiveDate(), c.getId(), d.legalName(),
                d.tradeName(), d.registrationType(), typeLabels.getOrDefault(d.registrationType(), d.registrationType()),
                d.gstin(), d.pan(), d.stateCode(), tenantFacade.stateName(d.stateCode()).orElse(d.stateCode()),
                d.addressLine1(), d.addressLine2(), d.pin(), d.city(), d.district(), d.phone(), d.email(),
                c.getUpdatedAt().isAfter(t.getUpdatedAt()) ? c.getUpdatedAt() : t.getUpdatedAt(),
                t.getVersion() + c.getVersion());
    }
}
