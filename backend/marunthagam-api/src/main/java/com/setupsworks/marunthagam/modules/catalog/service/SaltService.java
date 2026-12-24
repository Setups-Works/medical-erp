package com.setupsworks.marunthagam.modules.catalog.service;

import java.time.Clock;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.modules.audit.api.AuditAction;
import com.setupsworks.marunthagam.modules.audit.api.AuditEntity;
import com.setupsworks.marunthagam.modules.audit.api.AuditEvent;
import com.setupsworks.marunthagam.modules.audit.api.AuditRecorder;
import com.setupsworks.marunthagam.modules.catalog.repository.SaltStore;
import com.setupsworks.marunthagam.security.PermissionChecker;
import com.setupsworks.marunthagam.security.TenantContext;

import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * The salt master (/masters/salts, CAT-15): one active ingredient by name, once per tenant whatever the case or spacing.
 * Read needs {@code catalog.item.view}, change needs {@code catalog.item.manage}. Never deleted, only made inactive,
 * and not while an active composition uses it. Audited; updates are optimistic (If-Match = version).
 */
@Service
public class SaltService {

    public static final int DEFAULT_SIZE = 50;

    private final SaltStore store;
    private final PermissionChecker permissions;
    private final AuditRecorder audit;
    private final Clock clock;

    SaltService(SaltStore store, PermissionChecker permissions, AuditRecorder audit, Clock clock) {
        this.store = store;
        this.permissions = permissions;
        this.audit = audit;
        this.clock = clock;
    }

    public record Salt(UUID id, String name, boolean active, Instant updatedAt, long version) {
    }

    /** API_GUIDELINES.md page envelope. */
    public record SaltPage(List<Salt> items, int page, int size, long totalItems, int totalPages) {
    }

    public record StrengthUnit(String code, String label) {
    }

    /** The units a strength can be given in (platform list, not hard-coded). */
    public record SaltOptions(List<StrengthUnit> units) {
    }

    @Transactional(readOnly = true)
    public SaltOptions options() {
        permissions.require(ItemListService.VIEW);
        return new SaltOptions(store.units().stream().map(u -> new StrengthUnit(u[0], u[1])).toList());
    }

    @Transactional(readOnly = true)
    public SaltPage list(String q, Boolean active, int page, int size) {
        permissions.require(ItemListService.VIEW);
        UUID tenantId = TenantContext.requireTenantId();
        String term = q == null || q.isBlank() ? null : tidy(q);
        // long maths: page * size from the query string must not wrap; past the end is simply empty.
        long offset = (long) page * size;
        SaltStore.Page<SaltStore.SaltRow> rows = store.salts(tenantId, term, active,
                (int) Math.min(offset, Integer.MAX_VALUE), size);
        int totalPages = (int) ((rows.total() + size - 1) / size);
        return new SaltPage(rows.rows().stream().map(SaltService::view).toList(), page, size, rows.total(), totalPages);
    }

    @Transactional
    public Salt create(String rawName) {
        permissions.require(ItemEditService.MANAGE);
        UUID tenantId = TenantContext.requireTenantId();
        String name = tidy(rawName);
        if (store.saltNameTaken(tenantId, name, null)) {
            throw nameTaken();
        }
        UUID id;
        try {
            id = store.insertSalt(tenantId, name, TenantContext.userId().orElse(null), clock.instant());
        } catch (DuplicateKeyException e) {
            throw nameTaken(); // another save took the name between the check and the insert
        }
        audit.record(AuditEvent.of(AuditAction.CREATE, AuditEntity.SALT, id, "Added salt " + name)
                .after(Map.of("name", name)));
        return view(store.salt(tenantId, id, false).orElseThrow(SaltService::notFound));
    }

    @Transactional
    public Salt update(UUID id, String rawName, boolean active, long version) {
        permissions.require(ItemEditService.MANAGE);
        UUID tenantId = TenantContext.requireTenantId();
        String name = tidy(rawName);
        SaltStore.SaltRow current = store.salt(tenantId, id, true).orElseThrow(SaltService::notFound);
        if (current.version() != version) {
            throw new MarunthagamException(HttpStatus.CONFLICT, "COMMON_VERSION_CONFLICT",
                    "Someone else changed this just now. Reload to see the latest and try again.");
        }
        boolean renamed = !current.name().equals(name);
        boolean toggled = current.active() != active;
        if (!renamed && !toggled) {
            return view(current); // nothing changed: no new version, no audit entry
        }
        if (renamed && store.saltNameTaken(tenantId, name, id)) {
            throw nameTaken();
        }
        if (toggled && !active && store.saltInActiveComposition(tenantId, id)) {
            throw new MarunthagamException(HttpStatus.CONFLICT, "CATALOG_SALT_IN_ACTIVE_COMPOSITION",
                    "An active composition uses this salt. Make that composition inactive first.");
        }
        try {
            store.updateSalt(tenantId, id, name, active, TenantContext.userId().orElse(null), clock.instant());
        } catch (DuplicateKeyException e) {
            throw nameTaken();
        }
        Map<String, Object> before = new LinkedHashMap<>();
        Map<String, Object> after = new LinkedHashMap<>();
        if (renamed) {
            before.put("name", current.name());
            after.put("name", name);
        }
        if (toggled) {
            before.put("active", current.active());
            after.put("active", active);
        }
        audit.record(AuditEvent.of(AuditAction.UPDATE, AuditEntity.SALT, id, "Changed salt " + name).before(before)
                .after(after));
        return view(store.salt(tenantId, id, false).orElseThrow(SaltService::notFound));
    }

    /** Trimmed, runs of spaces collapsed: what is stored and compared. */
    static String tidy(String s) {
        return s.trim().replaceAll("\\s+", " ");
    }

    private static Salt view(SaltStore.SaltRow r) {
        return new Salt(r.id(), r.name(), r.active(), r.updatedAt(), r.version());
    }

    private static MarunthagamException notFound() {
        return new MarunthagamException(HttpStatus.NOT_FOUND, "CATALOG_SALT_NOT_FOUND", "This salt doesn't exist.");
    }

    private static MarunthagamException nameTaken() {
        return new MarunthagamException(HttpStatus.CONFLICT, "CATALOG_SALT_NAME_TAKEN", "This salt is already in the list.");
    }
}
