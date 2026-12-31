package com.setupsworks.marunthagam.modules.catalog.service;

import java.time.Clock;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.stream.Collectors;

import com.setupsworks.marunthagam.common.error.ErrorKind;
import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.common.gst.Gstin;
import com.setupsworks.marunthagam.common.persistence.Paging;
import com.setupsworks.marunthagam.common.persistence.SearchText;
import com.setupsworks.marunthagam.modules.audit.api.AuditAction;
import com.setupsworks.marunthagam.modules.audit.api.AuditEntity;
import com.setupsworks.marunthagam.modules.audit.api.AuditEvent;
import com.setupsworks.marunthagam.modules.audit.api.AuditRecorder;
import com.setupsworks.marunthagam.modules.catalog.domain.CompanyDetails;
import com.setupsworks.marunthagam.modules.catalog.domain.Manufacturer;
import com.setupsworks.marunthagam.modules.catalog.dto.request.ManufacturerRequest;
import com.setupsworks.marunthagam.modules.catalog.dto.response.ManufacturerPageResponse;
import com.setupsworks.marunthagam.modules.catalog.dto.response.ManufacturerResponse;
import com.setupsworks.marunthagam.modules.catalog.mapper.ManufacturerMapper;
import com.setupsworks.marunthagam.modules.catalog.repository.ManufacturerRepository;
import com.setupsworks.marunthagam.modules.catalog.repository.ManufacturerSpecifications;
import com.setupsworks.marunthagam.modules.tenancy.api.TenantFacade;
import com.setupsworks.marunthagam.security.TenantContext;

import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Page;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * The Manufacturer master (/masters/manufacturers, CAT-16): the companies brands and medicines point at. A company
 * makes medicines, sells them (marketer) or both, and may carry a GSTIN and contact details. The controller checks the
 * permission. Names are unique per tenant ignoring case, a GSTIN once per tenant; the GSTIN gets the format, PAN and
 * check-character checks and its state code must be a GST state in force (GSTIN fetch from the GST portal is PTY-15, not
 * here). Never deleted: made inactive, and not while an active brand uses it.
 */
@Service
public class ManufacturerService {

    private static final String NAME_INDEX = "ux_manufacturer_tenant_name";
    private static final String GSTIN_INDEX = "ux_manufacturer_tenant_gstin";

    private final ManufacturerRepository companies;
    private final ManufacturerMapper mapper;
    private final TenantFacade tenants;
    private final AuditRecorder audit;
    private final Clock clock;

    ManufacturerService(ManufacturerRepository companies, ManufacturerMapper mapper, TenantFacade tenants,
            AuditRecorder audit, Clock clock) {
        this.companies = companies;
        this.mapper = mapper;
        this.tenants = tenants;
        this.audit = audit;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public ManufacturerPageResponse list(String q, String role, Boolean active, int page, int size) {
        UUID tenantId = TenantContext.requireTenantId();
        String term = q == null || q.isBlank() ? null : SearchText.tidy(q);
        Page<Manufacturer> found = companies.findAll(
                ManufacturerSpecifications.matching(tenantId, term, role, active), Paging.at(page, size));
        return new ManufacturerPageResponse(responses(tenantId, found.getContent()), page, size,
                found.getTotalElements(), found.getTotalPages());
    }

    @Transactional
    public ManufacturerResponse create(ManufacturerRequest request) {
        UUID tenantId = TenantContext.requireTenantId();
        CompanyDetails details = checked(tenantId, request, UUID.randomUUID());
        Manufacturer company = save(new Manufacturer(tenantId, details, userId(), clock.instant()));
        audit.record(AuditEvent.of(AuditAction.CREATE, AuditEntity.MANUFACTURER, company.getId(),
                "Added company " + details.name()).after(auditValues(details)));
        return response(tenantId, company);
    }

    /**
     * The company with this name (ignoring case) as it is, or a new one, inside the transaction of the medicine that
     * names it. A new one makes medicines, or only sells them when {@code marketer}. Two people adding the same new
     * company at once: the second is told the name is taken and saves again.
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public Manufacturer findOrAdd(String name, boolean marketer) {
        return findOrAdd(name, marketer, "");
    }

    /** The same for a medicine import that may create missing manufacturers. */
    @Transactional(propagation = Propagation.MANDATORY)
    public Manufacturer findOrAddFromImport(String name) {
        return findOrAdd(name, false, " from an import");
    }

    private Manufacturer findOrAdd(String name, boolean marketer, String origin) {
        UUID tenantId = TenantContext.requireTenantId();
        return companies.findByName(tenantId, name).orElseGet(() -> {
            Manufacturer added = save(new Manufacturer(tenantId, new CompanyDetails(name, !marketer, marketer, null,
                    null, null, null, null, true), userId(), clock.instant()));
            audit.record(AuditEvent.of(AuditAction.CREATE, AuditEntity.MANUFACTURER, added.getId(),
                    "Added " + (marketer ? "marketer " : "manufacturer ") + name + origin).after(Map.of("name", name)));
            return added;
        });
    }

    @Transactional
    public ManufacturerResponse update(UUID id, ManufacturerRequest request, long version) {
        UUID tenantId = TenantContext.requireTenantId();
        Manufacturer company = companies.findForUpdate(tenantId, id)
                .orElseThrow(() -> new MarunthagamException(ErrorKind.NOT_FOUND, "CATALOG_MANUFACTURER_NOT_FOUND",
                        "This company doesn't exist."));
        if (company.getVersion() != version) {
            throw new MarunthagamException(ErrorKind.CONFLICT, "COMMON_VERSION_CONFLICT",
                    "Someone else changed this just now. Reload to see the latest and try again.");
        }
        CompanyDetails next = checked(tenantId, request, id);
        Map<String, Object> before = auditValues(company.details());
        Map<String, Object> after = auditValues(next);
        before.keySet().removeIf(k -> Objects.equals(before.get(k), after.get(k)));
        after.keySet().retainAll(before.keySet());
        if (before.isEmpty()) {
            return response(tenantId, company); // nothing changed: no new version, no audit entry
        }
        if (company.isActive() && !next.active() && companies.hasActiveBrands(tenantId, id)) {
            throw new MarunthagamException(ErrorKind.CONFLICT, "CATALOG_MANUFACTURER_HAS_ACTIVE_BRANDS",
                    "Active brands are made or sold by this company. Make those brands inactive first.");
        }
        company.change(next, userId(), clock.instant());
        save(company);
        audit.record(AuditEvent.of(AuditAction.UPDATE, AuditEntity.MANUFACTURER, id, "Changed company " + next.name())
                .before(before).after(after));
        return response(tenantId, company);
    }

    /** The values to store, after the business checks (the shape checks are the request's and the database's). */
    private CompanyDetails checked(UUID tenantId, ManufacturerRequest r, UUID exceptId) {
        if (!r.manufacturer() && !r.marketer()) {
            throw new MarunthagamException(ErrorKind.INVALID, "CATALOG_COMPANY_ROLE_REQUIRED",
                    "Choose whether it makes medicines, sells them, or both.");
        }
        String name = SearchText.tidy(r.name());
        if (companies.nameTaken(tenantId, name, exceptId)) {
            throw nameTaken();
        }
        String gstin = text(r.gstin());
        if (gstin != null) {
            gstin = gstin.toUpperCase(Locale.ROOT);
            checkGstin(gstin);
            if (companies.gstinTaken(tenantId, gstin, exceptId)) {
                throw gstinTaken();
            }
        }
        String email = text(r.email());
        return new CompanyDetails(name, r.manufacturer(), r.marketer(), gstin, text(r.contactPerson()),
                text(r.phone()), email == null ? null : email.toLowerCase(Locale.ROOT), text(r.address()),
                r.active() == null || r.active());
    }

    /** GSTIN_FETCH.md §4 steps 1, 3, 4 and then 2: format, PAN, check character, state code. */
    private void checkGstin(String gstin) {
        if (!Gstin.hasValidFormat(gstin)) {
            throw gstinInvalid("Enter the 15-character GSTIN, for example 33AAJCN0778N1ZZ.");
        }
        if (!Gstin.hasValidPan(gstin)) {
            throw gstinInvalid("Characters 3–12 of a GSTIN must be a PAN.");
        }
        if (!Gstin.hasValidCheckCharacter(gstin)) {
            throw gstinInvalid("This GSTIN has a typing mistake: the last character doesn't match.");
        }
        if (!tenants.isActiveState(Gstin.stateCode(gstin))) {
            throw new MarunthagamException(ErrorKind.INVALID, "CATALOG_GSTIN_STATE_UNKNOWN",
                    "The first two digits of this GSTIN are not a GST state code.");
        }
    }

    /** Writes at once, so a name or GSTIN another save took since the check is answered here. */
    private Manufacturer save(Manufacturer company) {
        try {
            return companies.saveAndFlush(company);
        } catch (DataIntegrityViolationException e) {
            String cause = String.valueOf(e.getMostSpecificCause().getMessage());
            if (cause.contains(GSTIN_INDEX)) {
                throw gstinTaken();
            }
            if (cause.contains(NAME_INDEX)) {
                throw nameTaken();
            }
            throw e;
        }
    }

    private ManufacturerResponse response(UUID tenantId, Manufacturer company) {
        return responses(tenantId, List.of(company)).getFirst();
    }

    /** One query for the brand counts and one for the medicine counts, however long the page is. */
    private List<ManufacturerResponse> responses(UUID tenantId, List<Manufacturer> page) {
        if (page.isEmpty()) {
            return List.of();
        }
        List<UUID> ids = page.stream().map(Manufacturer::getId).toList();
        Map<UUID, Long> brands = totals(companies.brandCounts(tenantId, ids));
        Map<UUID, Long> items = totals(companies.itemCounts(tenantId, ids));
        return page.stream().map(m -> mapper.toResponse(m, brands.getOrDefault(m.getId(), 0L),
                items.getOrDefault(m.getId(), 0L))).toList();
    }

    private static Map<UUID, Long> totals(List<ManufacturerRepository.Uses> uses) {
        return uses.stream().collect(Collectors.toMap(ManufacturerRepository.Uses::getCompanyId,
                ManufacturerRepository.Uses::getTotal));
    }

    private static Map<String, Object> auditValues(CompanyDetails d) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("name", d.name());
        m.put("manufacturer", d.manufacturer());
        m.put("marketer", d.marketer());
        m.put("gstin", d.gstin());
        m.put("contactPerson", d.contactPerson());
        m.put("phone", d.phone());
        m.put("email", d.email());
        m.put("address", d.address());
        m.put("active", d.active());
        return m;
    }

    /** Trimmed, blank = not set. */
    private static String text(String s) {
        return s == null || s.isBlank() ? null : s.trim();
    }

    private static UUID userId() {
        return TenantContext.userId().orElse(null);
    }

    private static MarunthagamException gstinInvalid(String message) {
        return new MarunthagamException(ErrorKind.INVALID, "CATALOG_GSTIN_INVALID", message);
    }

    private static MarunthagamException gstinTaken() {
        return new MarunthagamException(ErrorKind.CONFLICT, "CATALOG_GSTIN_TAKEN", "Another company already has this GSTIN.");
    }

    private static MarunthagamException nameTaken() {
        return new MarunthagamException(ErrorKind.CONFLICT, "CATALOG_MANUFACTURER_NAME_TAKEN",
                "A company with this name already exists.");
    }
}
