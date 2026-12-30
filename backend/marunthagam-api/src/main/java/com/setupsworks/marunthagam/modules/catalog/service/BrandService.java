package com.setupsworks.marunthagam.modules.catalog.service;

import java.time.Clock;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import com.setupsworks.marunthagam.common.error.ErrorKind;
import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.common.persistence.SearchText;
import com.setupsworks.marunthagam.modules.audit.api.AuditAction;
import com.setupsworks.marunthagam.modules.audit.api.AuditEntity;
import com.setupsworks.marunthagam.modules.audit.api.AuditEvent;
import com.setupsworks.marunthagam.modules.audit.api.AuditRecorder;
import com.setupsworks.marunthagam.modules.catalog.domain.Brand;
import com.setupsworks.marunthagam.modules.catalog.domain.Manufacturer;
import com.setupsworks.marunthagam.modules.catalog.dto.request.CreateBrandRequest;
import com.setupsworks.marunthagam.modules.catalog.dto.request.UpdateBrandRequest;
import com.setupsworks.marunthagam.modules.catalog.dto.response.BrandOptionsResponse;
import com.setupsworks.marunthagam.modules.catalog.dto.response.BrandPageResponse;
import com.setupsworks.marunthagam.modules.catalog.dto.response.BrandResponse;
import com.setupsworks.marunthagam.modules.catalog.mapper.BrandMapper;
import com.setupsworks.marunthagam.modules.catalog.repository.BrandRepository;
import com.setupsworks.marunthagam.modules.catalog.repository.BrandSpecifications;
import com.setupsworks.marunthagam.modules.catalog.repository.ManufacturerRepository;
import com.setupsworks.marunthagam.security.TenantContext;

import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * The Brand master (/masters/brands, CAT-16): a commercial name with the manufacturer that makes it and the marketer that
 * sells it (both optional, both from the manufacturer master). The controller checks the permission. A name is unique per
 * tenant ignoring case and spacing. Never deleted, only made inactive; audited; optimistic updates.
 */
@Service
public class BrandService {

    private static final String NAME_INDEX = "ux_brand_tenant_name";

    private final BrandRepository brands;
    private final ManufacturerRepository manufacturers;
    private final BrandMapper mapper;
    private final AuditRecorder audit;
    private final Clock clock;

    BrandService(BrandRepository brands, ManufacturerRepository manufacturers, BrandMapper mapper, AuditRecorder audit,
            Clock clock) {
        this.brands = brands;
        this.manufacturers = manufacturers;
        this.mapper = mapper;
        this.audit = audit;
        this.clock = clock;
    }

    /** The companies a brand can point at: every active manufacturer of the tenant. */
    @Transactional(readOnly = true)
    public BrandOptionsResponse options() {
        return new BrandOptionsResponse(
                manufacturers.findActive(TenantContext.requireTenantId()).stream().map(mapper::toOption).toList());
    }

    @Transactional(readOnly = true)
    public BrandPageResponse list(String q, UUID companyId, Boolean active, int page, int size) {
        UUID tenantId = TenantContext.requireTenantId();
        String term = q == null || q.isBlank() ? null : SearchText.tidy(q);
        // A page number so high that page * size would wrap is past the end anyway: simply empty.
        PageRequest wanted = PageRequest.of(Math.min(page, Integer.MAX_VALUE / size - 1), size);
        Page<Brand> found = brands.findAll(BrandSpecifications.matching(tenantId, term, companyId, active), wanted);
        return new BrandPageResponse(responses(tenantId, found.getContent()), page, size, found.getTotalElements(),
                found.getTotalPages());
    }

    @Transactional
    public BrandResponse create(CreateBrandRequest request) {
        UUID tenantId = TenantContext.requireTenantId();
        String name = SearchText.tidy(request.name());
        if (brands.nameTaken(tenantId, name, UUID.randomUUID())) {
            throw nameTaken();
        }
        requireCompany(tenantId, request.manufacturerId(), null);
        requireCompany(tenantId, request.marketerId(), null);
        Brand brand = save(new Brand(tenantId, name, request.manufacturerId(), request.marketerId(), userId(),
                clock.instant()));
        audit.record(AuditEvent.of(AuditAction.CREATE, AuditEntity.BRAND, brand.getId(), "Added brand " + name)
                .after(auditValues(brand, companyNames(tenantId, List.of(brand)))));
        return response(tenantId, brand);
    }

    @Transactional
    public BrandResponse update(UUID id, UpdateBrandRequest request, long version) {
        UUID tenantId = TenantContext.requireTenantId();
        Brand brand = brands.findForUpdate(tenantId, id).orElseThrow(BrandService::notFound);
        if (brand.getVersion() != version) {
            throw new MarunthagamException(ErrorKind.CONFLICT, "COMMON_VERSION_CONFLICT",
                    "Someone else changed this just now. Reload to see the latest and try again.");
        }
        String name = SearchText.tidy(request.name());
        // A company is checked only when it changes, so a brand keeps an inactive one it already has.
        requireCompany(tenantId, request.manufacturerId(), brand.getManufacturerId());
        requireCompany(tenantId, request.marketerId(), brand.getMarketerId());
        boolean renamed = !brand.getName().equals(name);
        if (!renamed && Objects.equals(brand.getManufacturerId(), request.manufacturerId())
                && Objects.equals(brand.getMarketerId(), request.marketerId()) && brand.isActive() == request.active()) {
            return response(tenantId, brand); // nothing changed: no new version, no audit entry
        }
        if (renamed && brands.nameTaken(tenantId, name, id)) {
            throw nameTaken();
        }
        Map<String, Object> before = auditValues(brand, companyNames(tenantId, List.of(brand)));
        brand.change(name, request.manufacturerId(), request.marketerId(), request.active(), userId(), clock.instant());
        save(brand);
        Map<String, Object> after = auditValues(brand, companyNames(tenantId, List.of(brand)));
        before.keySet().removeIf(k -> Objects.equals(before.get(k), after.get(k)));
        after.keySet().retainAll(before.keySet());
        audit.record(AuditEvent.of(AuditAction.UPDATE, AuditEntity.BRAND, id, "Changed brand " + name)
                .before(before).after(after));
        return response(tenantId, brand);
    }

    /**
     * Adds the brand a medicine names, inside that medicine's transaction; does nothing when the name is already there.
     * A company that is inactive is left out: a new brand never points at one.
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public void addIfMissing(String rawName, UUID manufacturerId, UUID marketerId) {
        UUID tenantId = TenantContext.requireTenantId();
        String name = SearchText.tidy(rawName);
        if (brands.nameTaken(tenantId, name, UUID.randomUUID())) {
            return;
        }
        Brand brand = save(new Brand(tenantId, name, activeOrNull(tenantId, manufacturerId),
                activeOrNull(tenantId, marketerId), userId(), clock.instant()));
        Map<String, Object> after = auditValues(brand, companyNames(tenantId, List.of(brand)));
        after.values().removeIf(Objects::isNull);
        audit.record(AuditEvent.of(AuditAction.CREATE, AuditEntity.BRAND, brand.getId(), "Added brand " + name)
                .after(after));
    }

    /** Writes at once, so a name another save took between the check and this insert is answered here. */
    private Brand save(Brand brand) {
        try {
            return brands.saveAndFlush(brand);
        } catch (DataIntegrityViolationException e) {
            if (String.valueOf(e.getMostSpecificCause().getMessage()).contains(NAME_INDEX)) {
                throw nameTaken();
            }
            throw e;
        }
    }

    /**
     * A company that is not the brand's current one must exist for this tenant (404, also another tenant's) and be active
     * (400).
     */
    private void requireCompany(UUID tenantId, UUID id, UUID current) {
        if (id == null) {
            return;
        }
        Manufacturer company = manufacturers.findByTenantIdAndId(tenantId, id)
                .orElseThrow(() -> new MarunthagamException(ErrorKind.NOT_FOUND, "CATALOG_MANUFACTURER_NOT_FOUND",
                        "This manufacturer doesn't exist."));
        if (!company.isActive() && !id.equals(current)) {
            throw new MarunthagamException(ErrorKind.INVALID, "CATALOG_MANUFACTURER_INACTIVE",
                    company.getName() + " is inactive. Choose another company or make it active first.");
        }
    }

    private UUID activeOrNull(UUID tenantId, UUID id) {
        return id == null ? null
                : manufacturers.findByTenantIdAndId(tenantId, id).filter(Manufacturer::isActive)
                        .map(Manufacturer::getId).orElse(null);
    }

    private BrandResponse response(UUID tenantId, Brand brand) {
        return responses(tenantId, List.of(brand)).getFirst();
    }

    /** One query for all names and one for all counts, however long the page is. */
    private List<BrandResponse> responses(UUID tenantId, List<Brand> page) {
        if (page.isEmpty()) {
            return List.of();
        }
        Map<UUID, String> names = companyNames(tenantId, page);
        Map<UUID, Long> counts = brands.itemCounts(tenantId, page.stream().map(Brand::getId).toList()).stream()
                .collect(Collectors.toMap(BrandRepository.ItemCount::getBrandId, BrandRepository.ItemCount::getItems));
        return page.stream().map(b -> mapper.toResponse(b, name(names, b.getManufacturerId()),
                name(names, b.getMarketerId()), counts.getOrDefault(b.getId(), 0L))).toList();
    }

    private Map<UUID, String> companyNames(UUID tenantId, Collection<Brand> of) {
        List<UUID> ids = of.stream().flatMap(b -> Stream.of(b.getManufacturerId(), b.getMarketerId()).filter(Objects::nonNull))
                .distinct().toList();
        return ids.isEmpty() ? Map.of()
                : manufacturers.findByTenantIdAndIdIn(tenantId, ids).stream()
                        .collect(Collectors.toMap(Manufacturer::getId, Manufacturer::getName));
    }

    private static String name(Map<UUID, String> names, UUID id) {
        return id == null ? null : names.get(id);
    }

    /** Audit view: companies by name. */
    private static Map<String, Object> auditValues(Brand brand, Map<UUID, String> names) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("name", brand.getName());
        m.put("manufacturer", name(names, brand.getManufacturerId()));
        m.put("marketer", name(names, brand.getMarketerId()));
        m.put("active", brand.isActive());
        return m;
    }

    private static UUID userId() {
        return TenantContext.userId().orElse(null);
    }

    private static MarunthagamException notFound() {
        return new MarunthagamException(ErrorKind.NOT_FOUND, "CATALOG_BRAND_NOT_FOUND", "This brand doesn't exist.");
    }

    private static MarunthagamException nameTaken() {
        return new MarunthagamException(ErrorKind.CONFLICT, "CATALOG_BRAND_NAME_TAKEN",
                "This brand is already in the list.");
    }
}
