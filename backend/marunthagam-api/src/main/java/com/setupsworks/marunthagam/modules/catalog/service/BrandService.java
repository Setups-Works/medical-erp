package com.setupsworks.marunthagam.modules.catalog.service;

import java.time.Clock;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.modules.audit.api.AuditAction;
import com.setupsworks.marunthagam.modules.audit.api.AuditEntity;
import com.setupsworks.marunthagam.modules.audit.api.AuditEvent;
import com.setupsworks.marunthagam.modules.audit.api.AuditRecorder;
import com.setupsworks.marunthagam.modules.catalog.repository.BrandStore;
import com.setupsworks.marunthagam.modules.catalog.repository.BrandStore.Maker;
import com.setupsworks.marunthagam.modules.catalog.repository.BrandStore.Values;
import com.setupsworks.marunthagam.security.PermissionChecker;
import com.setupsworks.marunthagam.security.TenantContext;

import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * The Brand master (/masters/brands, CAT-16): a commercial name with the manufacturer that makes it and the marketer that
 * sells it (both optional, both from the manufacturer master). Needs {@code catalog.item.manage} (the page's roles). A
 * name is unique per tenant ignoring case and spacing. Never deleted, only made inactive; audited; optimistic updates.
 */
@Service
public class BrandService {

    public static final int DEFAULT_SIZE = 50;

    private final BrandStore store;
    private final PermissionChecker permissions;
    private final AuditRecorder audit;
    private final Clock clock;

    BrandService(BrandStore store, PermissionChecker permissions, AuditRecorder audit, Clock clock) {
        this.store = store;
        this.permissions = permissions;
        this.audit = audit;
        this.clock = clock;
    }

    /** {@code itemCount}: medicines whose brand text equals this name (medicines are not linked to brands yet). */
    public record Brand(UUID id, String name, UUID manufacturerId, String manufacturerName, UUID marketerId,
            String marketerName, long itemCount, boolean active, Instant updatedAt, long version) {
    }

    /** API_GUIDELINES.md page envelope. */
    public record BrandPage(List<Brand> items, int page, int size, long totalItems, int totalPages) {
    }

    public record MakerOption(UUID id, String name) {
    }

    /** The companies a brand can point at: every active manufacturer of the tenant. */
    public record BrandOptions(List<MakerOption> manufacturers) {
    }

    /** The whole set of values (create and PUT). {@code name} is already tidied by the controller. */
    public record BrandChange(String name, UUID manufacturerId, UUID marketerId, boolean active, long version) {
    }

    @Transactional(readOnly = true)
    public BrandOptions options() {
        permissions.require(ItemEditService.MANAGE);
        return new BrandOptions(store.activeMakers(TenantContext.requireTenantId()).stream()
                .map(m -> new MakerOption(m.id(), m.name())).toList());
    }

    @Transactional(readOnly = true)
    public BrandPage list(String q, UUID makerId, Boolean active, int page, int size) {
        permissions.require(ItemEditService.MANAGE);
        UUID tenantId = TenantContext.requireTenantId();
        String term = q == null || q.isBlank() ? null : tidy(q);
        // long maths: page * size from the query string must not wrap; past the end is simply empty.
        long offset = (long) page * size;
        BrandStore.Page rows = store.page(tenantId, term, makerId, active, (int) Math.min(offset, Integer.MAX_VALUE),
                size);
        int totalPages = (int) ((rows.total() + size - 1) / size);
        return new BrandPage(rows.rows().stream().map(BrandService::view).toList(), page, size, rows.total(),
                totalPages);
    }

    @Transactional
    public Brand create(BrandChange c) {
        permissions.require(ItemEditService.MANAGE);
        UUID tenantId = TenantContext.requireTenantId();
        if (store.nameTaken(tenantId, c.name(), null)) {
            throw nameTaken();
        }
        makerFor(tenantId, c.manufacturerId(), null);
        makerFor(tenantId, c.marketerId(), null);
        UUID id;
        try {
            id = store.insert(tenantId, new Values(c.name(), c.manufacturerId(), c.marketerId(), true),
                    TenantContext.userId().orElse(null), clock.instant());
        } catch (DuplicateKeyException e) {
            throw nameTaken(); // another save took the name between the check and the insert
        }
        Brand created = view(store.find(tenantId, id, false).orElseThrow(BrandService::notFound));
        audit.record(AuditEvent.of(AuditAction.CREATE, AuditEntity.BRAND, id, "Added brand " + created.name())
                .after(auditValues(created)));
        return created;
    }

    @Transactional
    public Brand update(UUID id, BrandChange c) {
        permissions.require(ItemEditService.MANAGE);
        UUID tenantId = TenantContext.requireTenantId();
        BrandStore.Row current = store.find(tenantId, id, true).orElseThrow(BrandService::notFound);
        if (current.version() != c.version()) {
            throw new MarunthagamException(HttpStatus.CONFLICT, "COMMON_VERSION_CONFLICT",
                    "Someone else changed this just now. Reload to see the latest and try again.");
        }
        Values before = current.values();
        // A company is checked only when it changes, so a brand keeps an inactive one it already has.
        Maker manufacturer = makerFor(tenantId, c.manufacturerId(), before.manufacturerId());
        Maker marketer = makerFor(tenantId, c.marketerId(), before.marketerId());
        Values next = new Values(c.name(), c.manufacturerId(), c.marketerId(), c.active());
        Map<String, Object> was = auditValues(view(current));
        Map<String, Object> now = new LinkedHashMap<>();
        now.put("name", next.name());
        now.put("manufacturer", c.manufacturerId() == null ? null : name(manufacturer, current.manufacturerName()));
        now.put("marketer", c.marketerId() == null ? null : name(marketer, current.marketerName()));
        now.put("active", next.active());
        was.keySet().removeIf(k -> Objects.equals(was.get(k), now.get(k)));
        now.keySet().retainAll(was.keySet());
        if (was.isEmpty()) {
            return view(current); // nothing changed: no new version, no audit entry
        }
        if (!before.name().equals(next.name()) && store.nameTaken(tenantId, next.name(), id)) {
            throw nameTaken();
        }
        try {
            store.update(tenantId, id, next, TenantContext.userId().orElse(null), clock.instant());
        } catch (DuplicateKeyException e) {
            throw nameTaken();
        }
        audit.record(AuditEvent.of(AuditAction.UPDATE, AuditEntity.BRAND, id, "Changed brand " + next.name())
                .before(was).after(now));
        return view(store.find(tenantId, id, false).orElseThrow(BrandService::notFound));
    }

    /**
     * The manufacturer for an id, null for none. A company that is not the brand's current one must exist for this
     * tenant (404, also another tenant's) and be active (400).
     */
    private Maker makerFor(UUID tenantId, UUID id, UUID current) {
        if (id == null) {
            return null;
        }
        Maker m = store.maker(tenantId, id).orElseThrow(() -> new MarunthagamException(HttpStatus.NOT_FOUND,
                "CATALOG_MANUFACTURER_NOT_FOUND", "This manufacturer doesn't exist."));
        if (!m.active() && !id.equals(current)) {
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "CATALOG_MANUFACTURER_INACTIVE",
                    m.name() + " is inactive. Choose another company or make it active first.");
        }
        return m;
    }

    private static String name(Maker picked, String fallback) {
        return picked != null ? picked.name() : fallback;
    }

    /** Audit view: companies by name. */
    private static Map<String, Object> auditValues(Brand b) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("name", b.name());
        m.put("manufacturer", b.manufacturerName());
        m.put("marketer", b.marketerName());
        m.put("active", b.active());
        return m;
    }

    /** Trimmed, runs of spaces collapsed: what is stored and compared. */
    public static String tidy(String s) {
        return s.trim().replaceAll("\\s+", " ");
    }

    private static Brand view(BrandStore.Row r) {
        Values v = r.values();
        return new Brand(r.id(), v.name(), v.manufacturerId(), r.manufacturerName(), v.marketerId(),
                r.marketerName(), r.itemCount(), v.active(), r.updatedAt(), r.version());
    }

    private static MarunthagamException notFound() {
        return new MarunthagamException(HttpStatus.NOT_FOUND, "CATALOG_BRAND_NOT_FOUND", "This brand doesn't exist.");
    }

    private static MarunthagamException nameTaken() {
        return new MarunthagamException(HttpStatus.CONFLICT, "CATALOG_BRAND_NAME_TAKEN", "This brand is already in the list.");
    }
}
