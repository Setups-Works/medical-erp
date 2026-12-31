package com.setupsworks.marunthagam.modules.tenancy.service;

import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.modules.audit.api.AuditAction;
import com.setupsworks.marunthagam.modules.audit.api.AuditEntity;
import com.setupsworks.marunthagam.modules.audit.api.AuditEvent;
import com.setupsworks.marunthagam.modules.audit.api.AuditRecorder;
import com.setupsworks.marunthagam.modules.tenancy.repository.CentralControlStore;
import com.setupsworks.marunthagam.modules.tenancy.repository.CentralControlStore.Entity;
import com.setupsworks.marunthagam.modules.tenancy.repository.CentralControlStore.Push;
import com.setupsworks.marunthagam.modules.tenancy.repository.CentralControlStore.PushOutlet;
import com.setupsworks.marunthagam.modules.tenancy.repository.CentralControlStore.Snapshot;
import com.setupsworks.marunthagam.security.PermissionChecker;
import com.setupsworks.marunthagam.security.TenantContext;

import io.swagger.v3.oas.annotations.media.Schema;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Head-office control for chains (/admin/central-control, PLT-29). Items with their HSN and GST, price lists, offers, users and settings are kept once for the whole business; head office pushes them to its outlets
 * and the push log shows, per outlet, whether it has the push (an outlet with computers has it once each has synced after the push). The business chooses which fields an outlet may override for itself (no field is
 * allowed until chosen); an outlet's override is accepted only for an allowed field, and turning a field off removes the overrides already set on it. Needs central.control.view to see, central.control.manage to push,
 * change the policy and clear overrides, and central.override.set to override a field for an outlet.
 */
@Service
public class CentralControlService {

    public static final String VIEW = "central.control.view";
    public static final String MANAGE = "central.control.manage";
    public static final String OVERRIDE = "central.override.set";
    private static final int MAX_PAGE = 100;

    @Schema(name = "CentralLastPush")
    public record LastPush(String id, Instant at, String by, long records, long pendingOutlets) {
    }

    @Schema(name = "CentralEntity")
    public record EntityView(String code, String label, String description, long records, boolean changedSincePush, LastPush lastPush) {
    }

    @Schema(name = "CentralOutlet")
    public record OutletView(String id, String name, String code, boolean headOffice, long activeDevices, long overrides) {
    }

    @Schema(name = "CentralPolicyField")
    public record PolicyField(String field, String label, boolean allowed) {
    }

    @Schema(name = "CentralPolicyEntity")
    public record PolicyEntity(String entity, String label, List<PolicyField> fields) {
    }

    @Schema(name = "CentralControl")
    public record Status(List<EntityView> entities, List<OutletView> outlets, List<PolicyEntity> policy, boolean canManage, boolean canOverride) {
    }

    @Schema(name = "CentralPushOutlet")
    public record PushOutletView(String branchId, String branchName, String status, Instant deliveredAt) {
    }

    @Schema(name = "CentralPush")
    public record PushView(String id, String entity, String entityLabel, long records, String note, String by, Instant at, List<PushOutletView> outlets) {
    }

    @Schema(name = "CentralPushPage")
    public record PushPage(List<PushView> items, int page, int size, long totalItems, int totalPages) {
    }

    @Schema(name = "CentralPushRequest")
    public record PushRequest(UUID id, String entity, List<UUID> branchIds, String note) {
    }

    @Schema(name = "CentralPolicyChange")
    public record PolicyChange(String entity, String field, boolean allowed) {
    }

    @Schema(name = "CentralRecord")
    public record RecordView(String id, String label) {
    }

    @Schema(name = "OutletOverride")
    public record OverrideView(String id, String branchId, String branchName, String entity, String entityId, String entityLabel, String field, String fieldLabel, String value, String by, Instant at) {
    }

    @Schema(name = "OutletOverrideRequest")
    public record OverrideRequest(UUID id, UUID branchId, String entity, String entityId, String field, String value) {
    }

    private final CentralControlStore store;
    private final PermissionChecker permissions;
    private final AuditRecorder audit;
    private final Clock clock;

    CentralControlService(CentralControlStore store, PermissionChecker permissions, AuditRecorder audit, Clock clock) {
        this.store = store;
        this.permissions = permissions;
        this.audit = audit;
        this.clock = clock;
    }

    // ---------------------------------------------------------------- overview

    @Transactional
    public Status status() {
        permissions.require(VIEW);
        UUID tenantId = TenantContext.requireTenantId();
        store.deliverReady(tenantId, clock.instant());
        List<EntityView> entities = new ArrayList<>();
        for (Entity e : store.entities()) {
            Snapshot snap = store.snapshot(tenantId, e.code());
            Push last = store.latestPush(tenantId, e.code()).orElse(null);
            entities.add(new EntityView(e.code(), e.label(), e.description(), snap.records(), last == null ? snap.records() > 0 : !last.digest().equals(snap.digest()),
                    last == null ? null : new LastPush(last.id().toString(), last.at(), last.by(), last.records(), store.pendingOutlets(tenantId, last.id()))));
        }
        return new Status(entities, store.outlets(tenantId).stream().map(o -> new OutletView(o.id().toString(), o.name(), o.code(), o.headOffice(), o.activeDevices(), o.overrides())).toList(), policy(tenantId),
                permissions.has(MANAGE), permissions.has(OVERRIDE));
    }

    private List<PolicyEntity> policy(UUID tenantId) {
        Set<String> allowed = Set.copyOf(store.allowed(tenantId));
        Map<String, List<PolicyField>> byEntity = new LinkedHashMap<>();
        store.fields().forEach(f -> byEntity.computeIfAbsent(f.entity(), k -> new ArrayList<>()).add(new PolicyField(f.field(), f.label(), allowed.contains(f.entity() + "." + f.field()))));
        return store.entities().stream().filter(e -> byEntity.containsKey(e.code())).map(e -> new PolicyEntity(e.code(), e.label(), byEntity.get(e.code()))).toList();
    }

    // ---------------------------------------------------------------- pushes

    @Transactional
    public PushView push(PushRequest request) {
        permissions.require(MANAGE);
        UUID tenantId = TenantContext.requireTenantId();
        UUID by = TenantContext.userId().orElseThrow();
        if (request.id() == null) {
            throw invalid("id", "Send a client-made id so a retry doesn't push twice.");
        }
        Push replay = store.findPush(tenantId, request.id()).orElse(null);
        if (replay != null) {
            return views(tenantId, List.of(replay)).get(0);
        }
        String entity = request.entity() == null ? "" : request.entity();
        Entity def = store.entities().stream().filter(e -> e.code().equals(entity)).findFirst().orElseThrow(() -> invalid("entity", "Choose what to push."));
        String note = request.note() == null || request.note().isBlank() ? null : request.note().trim();
        if (note != null && note.length() > 200) {
            throw invalid("note", "Keep the note to 200 characters.");
        }
        List<CentralControlStore.Outlet> all = store.outlets(tenantId);
        Set<UUID> valid = all.stream().map(CentralControlStore.Outlet::id).collect(Collectors.toSet());
        List<UUID> targets;
        if (request.branchIds() == null || request.branchIds().isEmpty()) {
            targets = all.stream().filter(o -> !o.headOffice()).map(CentralControlStore.Outlet::id).toList();
        } else {
            if (!valid.containsAll(request.branchIds())) {
                throw invalid("branchIds", "One of the outlets is not part of this business.");
            }
            targets = request.branchIds().stream().distinct().toList();
        }
        if (targets.isEmpty()) {
            throw new MarunthagamException(HttpStatus.CONFLICT, "CENTRAL_NO_OUTLETS", "There is no outlet to push to. Add a branch first.");
        }
        store.deliverReady(tenantId, clock.instant());
        Snapshot snap = store.snapshot(tenantId, entity);
        Push last = store.latestPush(tenantId, entity).orElse(null);
        if (last != null && last.digest().equals(snap.digest()) && store.outletIdsOfPush(tenantId, last.id()).containsAll(targets) && store.allDelivered(tenantId, last.id())) {
            throw new MarunthagamException(HttpStatus.CONFLICT, "CENTRAL_NOTHING_CHANGED", "Nothing in " + def.label().toLowerCase() + " has changed since the last push, and every outlet has it.");
        }
        Instant now = clock.instant();
        store.insertPush(tenantId, request.id(), entity, snap, note, by, now, targets);
        store.deliverReady(tenantId, now);
        audit.record(AuditEvent.of(AuditAction.CREATE, AuditEntity.CENTRAL_PUSH, request.id().toString(), "Pushed " + def.label().toLowerCase() + " (" + snap.records() + " records) to " + targets.size() + " outlet" + (targets.size() == 1 ? "" : "s")));
        return views(tenantId, List.of(store.findPush(tenantId, request.id()).orElseThrow())).get(0);
    }

    @Transactional
    public PushPage pushes(String entity, UUID branchId, Integer page, Integer size) {
        permissions.require(VIEW);
        UUID tenantId = TenantContext.requireTenantId();
        if (entity != null && !store.entityExists(entity)) {
            throw invalid("entity", "That kind of data is not known.");
        }
        int s = size == null ? 20 : Math.min(Math.max(size, 1), MAX_PAGE);
        int p = Math.max(page == null ? 0 : page, 0);
        store.deliverReady(tenantId, clock.instant());
        long total = store.countPushes(tenantId, entity, branchId);
        List<PushView> items = views(tenantId, store.pushes(tenantId, entity, branchId, s, p * s));
        return new PushPage(items, p, s, total, (int) ((total + s - 1) / s));
    }

    private List<PushView> views(UUID tenantId, List<Push> pushes) {
        Map<String, String> labels = store.entities().stream().collect(Collectors.toMap(Entity::code, Entity::label));
        Map<UUID, List<PushOutlet>> outlets = store.pushOutlets(tenantId, pushes.stream().map(Push::id).toList()).stream().collect(Collectors.groupingBy(PushOutlet::pushId));
        return pushes.stream().map(p -> new PushView(p.id().toString(), p.entity(), labels.get(p.entity()), p.records(), p.note(), p.by(), p.at(),
                outlets.getOrDefault(p.id(), List.of()).stream().map(o -> new PushOutletView(o.branchId().toString(), o.branchName(), o.status(), o.deliveredAt())).toList())).toList();
    }

    // ---------------------------------------------------------------- which fields an outlet may override

    @Transactional
    public List<PolicyEntity> savePolicy(List<PolicyChange> changes) {
        permissions.require(MANAGE);
        UUID tenantId = TenantContext.requireTenantId();
        UUID by = TenantContext.userId().orElseThrow();
        if (changes == null || changes.isEmpty()) {
            throw invalid("changes", "Choose at least one field.");
        }
        for (PolicyChange c : changes) {
            if (c.entity() == null || c.field() == null || !store.fieldExists(c.entity(), c.field())) {
                throw invalid("changes", "One of the fields is not known.");
            }
        }
        Instant now = clock.instant();
        int changed = 0;
        int removed = 0;
        for (PolicyChange c : changes) {
            if (store.setPolicy(tenantId, c.entity(), c.field(), c.allowed(), by, now)) {
                changed++;
                if (!c.allowed()) {
                    removed += store.deleteOverridesOf(tenantId, c.entity(), c.field());
                }
            }
        }
        if (changed > 0) {
            int gone = removed;
            int n = changed;
            audit.record(AuditEvent.of(AuditAction.UPDATE, AuditEntity.OUTLET_POLICY, "policy", "Changed which fields outlets may override (" + n + " fields" + (gone > 0 ? ", " + gone + " overrides removed" : "") + ")"));
        }
        return policy(tenantId);
    }

    // ---------------------------------------------------------------- outlet overrides

    @Transactional(readOnly = true)
    public List<RecordView> records(String entity, String q) {
        permissions.require(VIEW);
        if (entity == null || !store.entityExists(entity)) {
            throw invalid("entity", "Choose what to look in.");
        }
        return store.records(TenantContext.requireTenantId(), entity, q == null || q.isBlank() ? null : q.trim(), 20).stream().map(r -> new RecordView(r.id(), r.label())).toList();
    }

    @Transactional(readOnly = true)
    public List<OverrideView> overrides(UUID branchId, String entity) {
        permissions.require(VIEW);
        return overrideViews(branchId, entity);
    }

    private List<OverrideView> overrideViews(UUID branchId, String entity) {
        UUID tenantId = TenantContext.requireTenantId();
        Map<String, String> fieldLabels = store.fields().stream().collect(Collectors.toMap(f -> f.entity() + "." + f.field(), CentralControlStore.Field::label));
        return store.overrides(tenantId, branchId, entity).stream().map(o -> new OverrideView(o.id().toString(), o.branchId().toString(), o.branchName(), o.entity(), o.entityId(),
                store.record(tenantId, o.entity(), o.entityId()).map(CentralControlStore.Record::label).orElse(o.entityId()), o.field(), fieldLabels.get(o.entity() + "." + o.field()), o.value(), o.by(), o.at())).toList();
    }

    @Transactional
    public OverrideView override(OverrideRequest r) {
        permissions.require(OVERRIDE);
        UUID tenantId = TenantContext.requireTenantId();
        UUID by = TenantContext.userId().orElseThrow();
        if (r.id() == null) {
            throw invalid("id", "Send a client-made id so a retry doesn't save twice.");
        }
        if (r.branchId() == null || !store.branchExists(tenantId, r.branchId())) {
            throw invalid("branchId", "Choose one of your outlets.");
        }
        if (r.entity() == null || r.field() == null || !store.fieldExists(r.entity(), r.field())) {
            throw invalid("field", "That field is not known.");
        }
        String value = r.value() == null ? "" : r.value().trim();
        if (value.isEmpty() || value.length() > 200) {
            throw invalid("value", "Enter a value of up to 200 characters.");
        }
        if (!store.isAllowed(tenantId, r.entity(), r.field())) {
            throw new MarunthagamException(HttpStatus.CONFLICT, "CENTRAL_OVERRIDE_NOT_ALLOWED", "Head office has not allowed outlets to change this field.").setProperty("field", "field");
        }
        if (r.entityId() == null || store.record(tenantId, r.entity(), r.entityId()).isEmpty()) {
            throw invalid("entityId", "We couldn’t find that record.");
        }
        UUID existing = store.overrideIdFor(tenantId, r.branchId(), r.entity(), r.entityId(), r.field()).orElse(null);
        UUID id = existing != null ? existing : r.id();
        store.upsertOverride(tenantId, id, r.branchId(), r.entity(), r.entityId(), r.field(), value, by, clock.instant());
        audit.record(AuditEvent.of(AuditAction.UPDATE, AuditEntity.OUTLET_OVERRIDE, id.toString(), "An outlet changed " + r.field() + " of " + r.entity().toLowerCase() + " " + r.entityId() + " for itself"));
        return overrideViews(r.branchId(), r.entity()).stream().filter(o -> o.id().equals(id.toString())).findFirst().orElseThrow();
    }

    @Transactional
    public void clear(UUID id) {
        permissions.require(MANAGE);
        UUID tenantId = TenantContext.requireTenantId();
        if (!store.deleteOverride(tenantId, id)) {
            throw new MarunthagamException(HttpStatus.NOT_FOUND, "CENTRAL_OVERRIDE_NOT_FOUND", "We couldn’t find that override.");
        }
        audit.record(AuditEvent.of(AuditAction.DELETE, AuditEntity.OUTLET_OVERRIDE, id.toString(), "Head office cleared an outlet override"));
    }

    private static MarunthagamException invalid(String field, String message) {
        return new MarunthagamException(HttpStatus.BAD_REQUEST, "CENTRAL_INVALID", message).setProperty("field", field);
    }
}
