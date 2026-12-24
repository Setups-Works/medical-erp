package com.setupsworks.marunthagam.modules.catalog.service;

import java.time.Clock;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.common.gst.Gstin;
import com.setupsworks.marunthagam.modules.audit.api.AuditAction;
import com.setupsworks.marunthagam.modules.audit.api.AuditEntity;
import com.setupsworks.marunthagam.modules.audit.api.AuditEvent;
import com.setupsworks.marunthagam.modules.audit.api.AuditRecorder;
import com.setupsworks.marunthagam.modules.catalog.repository.ManufacturerStore;
import com.setupsworks.marunthagam.modules.catalog.repository.ManufacturerStore.Values;
import com.setupsworks.marunthagam.modules.tenancy.api.TenantFacade;
import com.setupsworks.marunthagam.security.PermissionChecker;
import com.setupsworks.marunthagam.security.TenantContext;

import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * The Manufacturer master (/masters/manufacturers, CAT-16): the companies brands and medicines point at. A company
 * makes medicines, sells them (marketer) or both, and may carry a GSTIN and contact details. Needs
 * {@code catalog.item.manage} (the page's roles). Names are unique per tenant ignoring case, a GSTIN once per tenant;
 * the GSTIN gets the format, PAN and check-character checks and its state code must be a GST state in force (GSTIN
 * fetch from the GST portal is PTY-15, not here). Never deleted: made inactive, and not while an active brand uses it.
 */
@Service
public class ManufacturerService {

    private final ManufacturerStore store;
    private final TenantFacade tenants;
    private final PermissionChecker permissions;
    private final AuditRecorder audit;
    private final Clock clock;

    ManufacturerService(ManufacturerStore store, TenantFacade tenants, PermissionChecker permissions,
            AuditRecorder audit, Clock clock) {
        this.store = store;
        this.tenants = tenants;
        this.permissions = permissions;
        this.audit = audit;
        this.clock = clock;
    }

    /** {@code brandCount} / {@code itemCount}: brands made or sold by it, medicines that name it as manufacturer. */
    public record Manufacturer(UUID id, String name, boolean manufacturer, boolean marketer, String gstin,
            String contactPerson, String phone, String email, String address, long brandCount, long itemCount,
            boolean active, Instant updatedAt, long version) {
    }

    /** API_GUIDELINES.md page envelope. */
    public record ManufacturerPage(List<Manufacturer> items, int page, int size, long totalItems, int totalPages) {
    }

    /** The whole set of values (create and PUT). Text is already trimmed by the controller, blank = null. */
    public record ManufacturerChange(String name, boolean manufacturer, boolean marketer, String gstin,
            String contactPerson, String phone, String email, String address, boolean active, long version) {
    }

    @Transactional(readOnly = true)
    public ManufacturerPage list(String q, String role, Boolean active, int page, int size) {
        permissions.require(ItemEditService.MANAGE);
        UUID tenantId = TenantContext.requireTenantId();
        String term = q == null || q.isBlank() ? null : q.trim().replaceAll("\\s+", " ");
        // long maths: page * size from the query string must not wrap; past the end is simply empty.
        long offset = (long) page * size;
        ManufacturerStore.Page rows = store.page(tenantId, term, role, active,
                (int) Math.min(offset, Integer.MAX_VALUE), size);
        int totalPages = (int) ((rows.total() + size - 1) / size);
        return new ManufacturerPage(rows.rows().stream().map(ManufacturerService::view).toList(), page, size,
                rows.total(), totalPages);
    }

    @Transactional
    public Manufacturer create(ManufacturerChange c) {
        permissions.require(ItemEditService.MANAGE);
        UUID tenantId = TenantContext.requireTenantId();
        Values v = checked(tenantId, c, null);
        UUID id;
        try {
            id = store.insert(tenantId, v, TenantContext.userId().orElse(null), clock.instant());
        } catch (DuplicateKeyException e) {
            throw duplicate(e); // another save took the name or GSTIN between the check and the insert
        }
        audit.record(AuditEvent.of(AuditAction.CREATE, AuditEntity.MANUFACTURER, id, "Added company " + v.name())
                .after(auditValues(v)));
        return view(store.find(tenantId, id, false).orElseThrow(ManufacturerService::notFound));
    }

    @Transactional
    public Manufacturer update(UUID id, ManufacturerChange c) {
        permissions.require(ItemEditService.MANAGE);
        UUID tenantId = TenantContext.requireTenantId();
        ManufacturerStore.Row current = store.find(tenantId, id, true).orElseThrow(ManufacturerService::notFound);
        if (current.version() != c.version()) {
            throw new MarunthagamException(HttpStatus.CONFLICT, "COMMON_VERSION_CONFLICT",
                    "Someone else changed this just now. Reload to see the latest and try again.");
        }
        Values next = checked(tenantId, c, id);
        Map<String, Object> before = auditValues(current.values());
        Map<String, Object> after = auditValues(next);
        before.keySet().removeIf(k -> Objects.equals(before.get(k), after.get(k)));
        after.keySet().retainAll(before.keySet());
        if (before.isEmpty()) {
            return view(current); // nothing changed: no new version, no audit entry
        }
        if (current.values().active() && !next.active() && store.hasActiveBrands(tenantId, id)) {
            throw new MarunthagamException(HttpStatus.CONFLICT, "CATALOG_MANUFACTURER_HAS_ACTIVE_BRANDS",
                    "Active brands are made or sold by this company. Make those brands inactive first.");
        }
        try {
            store.update(tenantId, id, next, TenantContext.userId().orElse(null), clock.instant());
        } catch (DuplicateKeyException e) {
            throw duplicate(e);
        }
        audit.record(AuditEvent.of(AuditAction.UPDATE, AuditEntity.MANUFACTURER, id, "Changed company " + next.name())
                .before(before).after(after));
        return view(store.find(tenantId, id, false).orElseThrow(ManufacturerService::notFound));
    }

    /** The values to store, after the business checks (the shape checks are the controller's and the database's). */
    private Values checked(UUID tenantId, ManufacturerChange c, UUID exceptId) {
        if (!c.manufacturer() && !c.marketer()) {
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "CATALOG_COMPANY_ROLE_REQUIRED",
                    "Choose whether it makes medicines, sells them, or both.");
        }
        if (store.nameTaken(tenantId, c.name(), exceptId)) {
            throw new MarunthagamException(HttpStatus.CONFLICT, "CATALOG_MANUFACTURER_NAME_TAKEN",
                    "A company with this name already exists.");
        }
        String gstin = c.gstin() == null ? null : c.gstin().toUpperCase(java.util.Locale.ROOT);
        if (gstin != null) {
            checkGstin(gstin);
            if (store.gstinTaken(tenantId, gstin, exceptId)) {
                throw new MarunthagamException(HttpStatus.CONFLICT, "CATALOG_GSTIN_TAKEN",
                        "Another company already has this GSTIN.");
            }
        }
        String email = c.email() == null ? null : c.email().toLowerCase(java.util.Locale.ROOT);
        return new Values(c.name(), c.manufacturer(), c.marketer(), gstin, c.contactPerson(), c.phone(), email,
                c.address(), c.active());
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
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "CATALOG_GSTIN_STATE_UNKNOWN",
                    "The first two digits of this GSTIN are not a GST state code.");
        }
    }

    private static MarunthagamException gstinInvalid(String message) {
        return new MarunthagamException(HttpStatus.BAD_REQUEST, "CATALOG_GSTIN_INVALID", message);
    }

    /** The unique index that fired decides the message: the name or the GSTIN. */
    private static MarunthagamException duplicate(DuplicateKeyException e) {
        String m = String.valueOf(e.getMessage());
        return m.contains("ux_manufacturer_tenant_gstin")
                ? new MarunthagamException(HttpStatus.CONFLICT, "CATALOG_GSTIN_TAKEN", "Another company already has this GSTIN.")
                : new MarunthagamException(HttpStatus.CONFLICT, "CATALOG_MANUFACTURER_NAME_TAKEN",
                        "A company with this name already exists.");
    }

    private static Map<String, Object> auditValues(Values v) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("name", v.name());
        m.put("manufacturer", v.manufacturer());
        m.put("marketer", v.marketer());
        m.put("gstin", v.gstin());
        m.put("contactPerson", v.contactPerson());
        m.put("phone", v.phone());
        m.put("email", v.email());
        m.put("address", v.address());
        m.put("active", v.active());
        return m;
    }

    private static Manufacturer view(ManufacturerStore.Row r) {
        Values v = r.values();
        return new Manufacturer(r.id(), v.name(), v.manufacturer(), v.marketer(), v.gstin(), v.contactPerson(),
                v.phone(), v.email(), v.address(), r.brandCount(), r.itemCount(), v.active(), r.updatedAt(),
                r.version());
    }

    private static MarunthagamException notFound() {
        return new MarunthagamException(HttpStatus.NOT_FOUND, "CATALOG_MANUFACTURER_NOT_FOUND",
                "This company doesn't exist.");
    }
}
