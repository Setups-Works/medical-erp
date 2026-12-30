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
import com.setupsworks.marunthagam.modules.catalog.repository.RackStore;
import com.setupsworks.marunthagam.modules.catalog.repository.RackStore.Values;
import com.setupsworks.marunthagam.security.PermissionChecker;
import com.setupsworks.marunthagam.security.TenantContext;

import io.swagger.v3.oas.annotations.media.Schema;

import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Rack management (/inventory/racks, CAT-07): the rack / shelf / bin locations of each branch. Read needs
 * {@code catalog.rack.view}, change needs {@code catalog.rack.manage}. The code is stored upper-case and is unique per
 * branch; a rack is never deleted, only made inactive, and never moves to another branch. Audited; updates are
 * optimistic (If-Match = version). A medicine is kept on at most one rack per branch: putting it on another moves it.
 * A rack that still holds medicines can't be made inactive.
 */
@Service
public class RackService {

    public static final String VIEW = "catalog.rack.view";
    public static final String MANAGE = "catalog.rack.manage";

    private final RackStore store;
    private final PermissionChecker permissions;
    private final AuditRecorder audit;
    private final Clock clock;

    RackService(RackStore store, PermissionChecker permissions, AuditRecorder audit, Clock clock) {
        this.store = store;
        this.permissions = permissions;
        this.audit = audit;
        this.clock = clock;
    }

    public record Rack(UUID id, UUID branchId, String branchName, String code, String name, String note,
            boolean active, long itemCount, Instant updatedAt, long version) {
    }

    /** API_GUIDELINES.md page envelope. */
    public record RackPage(List<Rack> items, int page, int size, long totalItems, int totalPages) {
    }

    /** The whole set of values (create and PUT), as the client sent them; the service tidies the text. */
    public record RackChange(String code, String name, String note, boolean active, long version) {
    }

    @Schema(name = "RackItem")
    public record RackItem(UUID itemId, String itemCode, String itemName, boolean active) {
    }

    @Schema(name = "RackItemPage")
    public record RackItemPage(List<RackItem> items, int page, int size, long totalItems, int totalPages) {
    }

    /** {@code placed} counts the medicines that were new to this rack; the others were already on it. */
    @Schema(name = "RackPlaced")
    public record Placed(int placed, Rack rack) {
    }

    @Schema(name = "ItemRackPlace")
    public record ItemPlace(UUID branchId, String branchName, UUID rackId, String rackCode, String rackName) {
    }

    @Schema(name = "ItemRackPlaces")
    public record ItemPlaces(List<ItemPlace> items) {
    }

    @Transactional(readOnly = true)
    public RackPage list(UUID branchId, String q, Boolean active, int page, int size) {
        permissions.require(VIEW);
        UUID tenantId = TenantContext.requireTenantId();
        if (branchId != null && !store.branchExists(tenantId, branchId)) {
            throw branchNotFound();
        }
        String term = q == null || q.isBlank() ? null : tidy(q);
        // long maths: page * size from the query string must not wrap; past the end is simply empty.
        long offset = (long) page * size;
        RackStore.Page rows = store.page(tenantId, branchId, term, active,
                (int) Math.min(offset, Integer.MAX_VALUE), size);
        int totalPages = (int) ((rows.total() + size - 1) / size);
        return new RackPage(rows.rows().stream().map(RackService::view).toList(), page, size, rows.total(),
                totalPages);
    }

    @Transactional
    public Rack create(UUID branchId, RackChange c) {
        permissions.require(MANAGE);
        UUID tenantId = TenantContext.requireTenantId();
        if (!store.branchExists(tenantId, branchId)) {
            throw branchNotFound(); // another tenant's branch looks the same as one that doesn't exist
        }
        Values v = values(c);
        if (store.codeTaken(tenantId, branchId, v.code(), null)) {
            throw codeTaken();
        }
        UUID id;
        try {
            id = store.insert(tenantId, branchId, v, TenantContext.userId().orElse(null), clock.instant());
        } catch (DuplicateKeyException e) {
            throw codeTaken(); // another save took the code between the check and the insert
        }
        Map<String, Object> after = auditValues(v);
        after.put("branchId", branchId);
        audit.record(AuditEvent.of(AuditAction.CREATE, AuditEntity.RACK, id, "Added rack " + v.code()).after(after));
        return view(store.find(tenantId, id, false).orElseThrow(RackService::notFound));
    }

    @Transactional
    public Rack update(UUID id, RackChange c) {
        permissions.require(MANAGE);
        UUID tenantId = TenantContext.requireTenantId();
        RackStore.Row current = store.find(tenantId, id, true).orElseThrow(RackService::notFound);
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
        if (store.codeTaken(tenantId, current.branchId(), next.code(), id)) {
            throw codeTaken();
        }
        if (current.values().active() && !next.active() && current.itemCount() > 0) {
            throw new MarunthagamException(HttpStatus.CONFLICT, "CATALOG_RACK_NOT_EMPTY", "This rack still holds "
                    + current.itemCount() + (current.itemCount() == 1 ? " medicine" : " medicines")
                    + ". Move them to another rack first.");
        }
        try {
            store.update(tenantId, id, next, TenantContext.userId().orElse(null), clock.instant());
        } catch (DuplicateKeyException e) {
            throw codeTaken();
        }
        audit.record(AuditEvent.of(AuditAction.UPDATE, AuditEntity.RACK, id, "Changed rack " + next.code())
                .before(before).after(after));
        return view(store.find(tenantId, id, false).orElseThrow(RackService::notFound));
    }

    /** The medicines kept on a rack, by name. */
    @Transactional(readOnly = true)
    public RackItemPage items(UUID id, int page, int size) {
        permissions.require(VIEW);
        UUID tenantId = TenantContext.requireTenantId();
        store.find(tenantId, id, false).orElseThrow(RackService::notFound);
        RackStore.KeptPage rows = store.kept(tenantId, id, (int) Math.min((long) page * size, Integer.MAX_VALUE), size);
        return new RackItemPage(rows.rows().stream().map(k -> new RackItem(k.itemId(), k.itemCode(), k.itemName(), k.active())).toList(),
                page, size, rows.total(), (int) ((rows.total() + size - 1) / size));
    }

    /** Puts medicines on a rack; one kept elsewhere in the same branch moves here. All or nothing. */
    @Transactional
    public Placed place(UUID id, List<UUID> itemIds) {
        permissions.require(MANAGE);
        UUID tenantId = TenantContext.requireTenantId();
        RackStore.Row rack = store.find(tenantId, id, true).orElseThrow(RackService::notFound);
        if (!rack.values().active()) {
            throw new MarunthagamException(HttpStatus.CONFLICT, "CATALOG_RACK_INACTIVE",
                    "This rack is inactive. Make it active first.");
        }
        List<UUID> wanted = itemIds.stream().distinct().toList();
        if (store.placeable(tenantId, wanted).size() != wanted.size()) {
            throw new MarunthagamException(HttpStatus.NOT_FOUND, "CATALOG_ITEM_NOT_FOUND",
                    "One of these medicines doesn't exist or is inactive. Nothing was changed.").setProperty("field", "itemIds");
        }
        int placed = store.place(tenantId, rack.branchId(), id, wanted, TenantContext.userId().orElse(null), clock.instant());
        if (placed > 0) {
            audit.record(AuditEvent.of(AuditAction.UPDATE, AuditEntity.RACK, id, "Put " + placed
                    + (placed == 1 ? " medicine" : " medicines") + " on rack " + rack.values().code()).after(Map.of("itemIds", wanted)));
        }
        return new Placed(placed, view(store.find(tenantId, id, false).orElseThrow(RackService::notFound)));
    }

    /** Taking off a medicine that isn't there changes nothing. */
    @Transactional
    public void takeOff(UUID id, UUID itemId) {
        permissions.require(MANAGE);
        UUID tenantId = TenantContext.requireTenantId();
        RackStore.Row rack = store.find(tenantId, id, true).orElseThrow(RackService::notFound);
        if (store.takeOff(tenantId, id, itemId) > 0) {
            audit.record(AuditEvent.of(AuditAction.UPDATE, AuditEntity.RACK, id, "Took a medicine off rack " + rack.values().code())
                    .before(Map.of("itemId", itemId)));
        }
    }

    /** The rack of one medicine at each branch that has set one. */
    @Transactional(readOnly = true)
    public ItemPlaces placesOf(UUID itemId) {
        permissions.require(VIEW);
        return new ItemPlaces(store.places(TenantContext.requireTenantId(), itemId).stream()
                .map(p -> new ItemPlace(p.branchId(), p.branchName(), p.rackId(), p.code(), p.name())).toList());
    }

    /** Code trimmed and upper-cased, name trimmed with runs of spaces collapsed, an empty note stored as none. */
    static Values values(RackChange c) {
        String note = c.note() == null ? null : tidy(c.note());
        return new Values(c.code().trim().toUpperCase(Locale.ROOT), tidy(c.name()),
                note == null || note.isEmpty() ? null : note, c.active());
    }

    static String tidy(String s) {
        return s.trim().replaceAll("\\s+", " ");
    }

    private static Map<String, Object> auditValues(Values v) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("code", v.code());
        m.put("name", v.name());
        m.put("note", v.note());
        m.put("active", v.active());
        return m;
    }

    private static Rack view(RackStore.Row r) {
        Values v = r.values();
        return new Rack(r.id(), r.branchId(), r.branchName(), v.code(), v.name(), v.note(), v.active(),
                r.itemCount(), r.updatedAt(), r.version());
    }

    private static MarunthagamException notFound() {
        return new MarunthagamException(HttpStatus.NOT_FOUND, "CATALOG_RACK_NOT_FOUND", "This rack doesn't exist.");
    }

    private static MarunthagamException branchNotFound() {
        return new MarunthagamException(HttpStatus.NOT_FOUND, "CATALOG_BRANCH_NOT_FOUND", "This branch doesn't exist.");
    }

    private static MarunthagamException codeTaken() {
        return new MarunthagamException(HttpStatus.CONFLICT, "CATALOG_RACK_CODE_TAKEN",
                "This branch already has a rack with this code.");
    }
}
