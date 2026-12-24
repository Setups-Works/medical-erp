package com.setupsworks.marunthagam.modules.catalog.service;

import java.time.Clock;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.modules.audit.api.AuditAction;
import com.setupsworks.marunthagam.modules.audit.api.AuditEntity;
import com.setupsworks.marunthagam.modules.audit.api.AuditEvent;
import com.setupsworks.marunthagam.modules.audit.api.AuditRecorder;
import com.setupsworks.marunthagam.modules.catalog.repository.UnitStore;
import com.setupsworks.marunthagam.modules.catalog.repository.UnitStore.Values;
import com.setupsworks.marunthagam.security.PermissionChecker;
import com.setupsworks.marunthagam.security.TenantContext;

import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * The Unit master (/masters/units, CAT-17): the units stock is counted and sold in, and whether a quantity in one may
 * have decimals. Read needs {@code catalog.item.view}, change needs {@code catalog.item.manage}. The code is stored
 * upper-case and is unique per tenant; the name is unique per tenant ignoring case and extra spaces. Never deleted, only
 * made inactive. Audited; updates are optimistic (If-Match = version). Conversions between units are P4.
 */
@Service
public class UnitService {

    private final UnitStore store;
    private final PermissionChecker permissions;
    private final AuditRecorder audit;
    private final Clock clock;

    UnitService(UnitStore store, PermissionChecker permissions, AuditRecorder audit, Clock clock) {
        this.store = store;
        this.permissions = permissions;
        this.audit = audit;
        this.clock = clock;
    }

    public record Unit(UUID id, String code, String name, boolean allowsDecimal, boolean active, Instant updatedAt,
            long version) {
    }

    /** API_GUIDELINES.md page envelope. */
    public record UnitPage(List<Unit> items, int page, int size, long totalItems, int totalPages) {
    }

    /** The whole set of values (create and PUT), as the client sent them; the service tidies code and name. */
    public record UnitChange(String code, String name, boolean allowsDecimal, boolean active, long version) {
    }

    @Transactional(readOnly = true)
    public UnitPage list(String q, Boolean active, int page, int size) {
        permissions.require(ItemListService.VIEW);
        UUID tenantId = TenantContext.requireTenantId();
        String term = q == null || q.isBlank() ? null : tidyName(q);
        // long maths: page * size from the query string must not wrap; past the end is simply empty.
        long offset = (long) page * size;
        UnitStore.Page rows = store.page(tenantId, term, active, (int) Math.min(offset, Integer.MAX_VALUE), size);
        int totalPages = (int) ((rows.total() + size - 1) / size);
        return new UnitPage(rows.rows().stream().map(UnitService::view).toList(), page, size, rows.total(), totalPages);
    }

    @Transactional
    public Unit create(UnitChange c) {
        permissions.require(ItemEditService.MANAGE);
        UUID tenantId = TenantContext.requireTenantId();
        Values v = values(c);
        checkFree(tenantId, v, null);
        UUID id;
        try {
            id = store.insert(tenantId, v, TenantContext.userId().orElse(null), clock.instant());
        } catch (DuplicateKeyException e) {
            throw duplicate(e); // another save took the code or name between the check and the insert
        }
        audit.record(AuditEvent.of(AuditAction.CREATE, AuditEntity.UNIT, id, "Added unit " + v.name())
                .after(auditValues(v)));
        return view(store.find(tenantId, id, false).orElseThrow(UnitService::notFound));
    }

    @Transactional
    public Unit update(UUID id, UnitChange c) {
        permissions.require(ItemEditService.MANAGE);
        UUID tenantId = TenantContext.requireTenantId();
        UnitStore.Row current = store.find(tenantId, id, true).orElseThrow(UnitService::notFound);
        if (current.version() != c.version()) {
            throw new MarunthagamException(HttpStatus.CONFLICT, "COMMON_VERSION_CONFLICT",
                    "Someone else changed this just now. Reload to see the latest and try again.");
        }
        Values next = values(c);
        Map<String, Object> before = auditValues(current.values());
        Map<String, Object> after = auditValues(next);
        before.keySet().removeIf(k -> Objects.equals(before.get(k), after.get(k)));
        after.keySet().retainAll(before.keySet());
        if (before.isEmpty()) {
            return view(current); // nothing changed: no new version, no audit entry
        }
        checkFree(tenantId, next, id);
        try {
            store.update(tenantId, id, next, TenantContext.userId().orElse(null), clock.instant());
        } catch (DuplicateKeyException e) {
            throw duplicate(e);
        }
        audit.record(AuditEvent.of(AuditAction.UPDATE, AuditEntity.UNIT, id, "Changed unit " + next.name())
                .before(before).after(after));
        return view(store.find(tenantId, id, false).orElseThrow(UnitService::notFound));
    }

    /** Code trimmed and upper-cased, name trimmed with runs of spaces collapsed: what is stored and compared. */
    static Values values(UnitChange c) {
        return new Values(normaliseCode(c.code()), tidyName(c.name()), c.allowsDecimal(), c.active());
    }

    static String normaliseCode(String code) {
        return code.trim().toUpperCase(Locale.ROOT);
    }

    static String tidyName(String s) {
        return s.trim().replaceAll("\\s+", " ");
    }

    private void checkFree(UUID tenantId, Values v, UUID exceptId) {
        if (store.codeTaken(tenantId, v.code(), exceptId)) {
            throw codeTaken();
        }
        if (store.nameTaken(tenantId, v.name(), exceptId)) {
            throw nameTaken();
        }
    }

    /** The unique index that fired decides the message: the code or the name. */
    private static MarunthagamException duplicate(DuplicateKeyException e) {
        return String.valueOf(e.getMessage()).contains("uq_unit_tenant_code") ? codeTaken() : nameTaken();
    }

    private static Map<String, Object> auditValues(Values v) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("code", v.code());
        m.put("name", v.name());
        m.put("allowsDecimal", v.allowsDecimal());
        m.put("active", v.active());
        return m;
    }

    private static Unit view(UnitStore.Row r) {
        Values v = r.values();
        return new Unit(r.id(), v.code(), v.name(), v.allowsDecimal(), v.active(), r.updatedAt(), r.version());
    }

    private static MarunthagamException notFound() {
        return new MarunthagamException(HttpStatus.NOT_FOUND, "CATALOG_UNIT_NOT_FOUND", "This unit doesn't exist.");
    }

    private static MarunthagamException codeTaken() {
        return new MarunthagamException(HttpStatus.CONFLICT, "CATALOG_UNIT_CODE_TAKEN", "Another unit already has this code.");
    }

    private static MarunthagamException nameTaken() {
        return new MarunthagamException(HttpStatus.CONFLICT, "CATALOG_UNIT_NAME_TAKEN", "A unit with this name already exists.");
    }
}
