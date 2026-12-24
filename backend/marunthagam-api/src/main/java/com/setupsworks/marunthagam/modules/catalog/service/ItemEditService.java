package com.setupsworks.marunthagam.modules.catalog.service;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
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
import com.setupsworks.marunthagam.modules.catalog.domain.ItemFieldRules;
import com.setupsworks.marunthagam.modules.catalog.repository.CategoryStore;
import com.setupsworks.marunthagam.modules.catalog.repository.ItemProfileQueries.Named;
import com.setupsworks.marunthagam.modules.catalog.repository.ItemProfileQueries.UnitRef;
import com.setupsworks.marunthagam.modules.catalog.repository.ItemQueries;
import com.setupsworks.marunthagam.modules.catalog.repository.ItemStore;
import com.setupsworks.marunthagam.modules.catalog.repository.UnitStore;
import com.setupsworks.marunthagam.modules.catalog.service.ItemListService.ManufacturerOption;
import com.setupsworks.marunthagam.modules.catalog.service.ItemListService.ScheduleOption;
import com.setupsworks.marunthagam.security.PermissionChecker;
import com.setupsworks.marunthagam.security.TenantContext;

import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * One medicine: read it (catalog.item.view) and change it (catalog.item.manage) on the Edit medicine page
 * (/masters/items/[id]/edit, CAT-01). Updates are optimistic (If-Match = version) and audited with the changed
 * values before and after (rule 10). A medicine is never deleted here: it is made inactive (catalog rule 3).
 */
@Service
public class ItemEditService {

    public static final String MANAGE = "catalog.item.manage";

    private final ItemStore store;
    private final ItemQueries queries;
    private final PermissionChecker permissions;
    private final AuditRecorder audit;
    private final Clock clock;
    private final ItemMastersService masters;

    ItemEditService(ItemStore store, ItemQueries queries, PermissionChecker permissions, AuditRecorder audit,
            Clock clock, ItemMastersService masters) {
        this.masters = masters;
        this.store = store;
        this.queries = queries;
        this.permissions = permissions;
        this.audit = audit;
        this.clock = clock;
    }

    /**
     * A medicine with everything the edit form shows. {@code packQuantity} is a decimal string; {@code schedule} /
     * {@code rxRequired} are null until a pharmacist confirms them. {@code version} is also the response's ETag.
     * {@code discontinuedAt} / {@code discontinuedReason} / {@code replacement} are null unless the medicine is flagged
     * discontinued (CAT-28); {@code replacement} is also null when none was chosen.
     * {@code mergedIntoId} / {@code mergedIntoName} / {@code mergedAt} are set when the medicine was merged into
     * another (Item merge): it is then read-only and inactive.
     */
    public record ItemDetail(UUID id, String code, String name, String printName, String brand, String genericName,
            String composition, UUID manufacturerId, String manufacturerName, String dosageForm, String packType,
            String packQuantity, String packLabel, String schedule, String scheduleLabel, Boolean rxRequired,
            String hsnCode, String source, boolean active, LocalDate discontinuedAt, String discontinuedReason,
            ReplacementItem replacement, Instant createdAt, Instant updatedAt, long version, UUID mergedIntoId,
            String mergedIntoName, Instant mergedAt, String marketedBy, Named category, Named therapeuticClass,
            UnitRef packUnit) {
    }

    /** The medicine suggested instead of a discontinued one. */
    public record ReplacementItem(UUID id, String name) {
    }

    /** Lists for the form (rule 13): every active manufacturer, dosage forms in use, the schedule list. */
    public record ItemFormOptions(List<ManufacturerOption> manufacturers, List<String> dosageForms,
            List<ScheduleOption> schedules) {
    }

    /**
     * The whole set of editable values (PUT). Text is already trimmed by the controller, blank = null.
     * {@code manufacturerName} picks the tenant's manufacturer with that name, adding it when it is new.
     */
    public record ItemChange(String code, String name, String printName, String brand, String genericName,
            String composition, String manufacturerName, String dosageForm, String packType, BigDecimal packQuantity,
            String packLabel, String schedule, Boolean rxRequired, String hsnCode, boolean active, long version, String marketedBy) {
    }

    /**
     * What the medicine is filed under (PUT, optional). For each, the id wins; the name is looked up and added when new;
     * neither clears it. Without this block all three stay as they are.
     */
    public record GroupChange(UUID categoryId, String categoryName, UUID therapeuticClassId,
            String therapeuticClassName, UUID packUnitId, String packUnitName) {
    }

    @Transactional(readOnly = true)
    public ItemDetail get(UUID id) {
        permissions.require(ItemListService.VIEW);
        UUID tenantId = TenantContext.requireTenantId();
        return detail(store.find(tenantId, id, false).orElseThrow(ItemEditService::notFound), queries.schedules());
    }

    @Transactional(readOnly = true)
    public ItemFormOptions formOptions() {
        permissions.require(MANAGE);
        UUID tenantId = TenantContext.requireTenantId();
        return new ItemFormOptions(
                store.activeManufacturers(tenantId).stream().map(m -> new ManufacturerOption(m.id(), m.name()))
                        .toList(),
                queries.dosageFormsInUse(tenantId),
                queries.schedules().stream().map(s -> new ScheduleOption(s[0], s[1])).toList());
    }

    /**
     * Saves the medicine and adds the masters it names that don't exist yet ({@link ItemMastersService}).
     * {@code fromReference}: the medicine reference filled the form, so its composition can be read into salts.
     */
    @Transactional
    public ItemDetail update(UUID id, ItemChange c, GroupChange groupChange, boolean fromReference) {
        permissions.require(MANAGE);
        UUID tenantId = TenantContext.requireTenantId();
        UUID userId = TenantContext.userId().orElse(null);
        Instant now = clock.instant();
        List<String[]> schedules = queries.schedules();

        ItemStore.Detail current = store.find(tenantId, id, true).orElseThrow(ItemEditService::notFound);
        if (current.mergedIntoId() != null) {
            throw new MarunthagamException(HttpStatus.CONFLICT, "CATALOG_ITEM_MERGED", ItemMergeService.MERGED_MESSAGE);
        }
        if (current.version() != c.version()) {
            throw new MarunthagamException(HttpStatus.CONFLICT, "COMMON_VERSION_CONFLICT",
                    "Someone else changed this medicine just now. Reload to see the latest and try again.");
        }
        String schedule = c.schedule() == null ? null : c.schedule().toUpperCase(Locale.ROOT);
        if (schedule != null && schedules.stream().noneMatch(s -> s[0].equals(schedule))) {
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "CATALOG_SCHEDULE_UNKNOWN",
                    ItemFieldRules.SCHEDULE_UNKNOWN_MESSAGE);
        }
        if (c.packQuantity() != null && c.packQuantity().signum() <= 0) {
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "CATALOG_PACK_QUANTITY_INVALID",
                    ItemFieldRules.PACK_QUANTITY_INVALID_MESSAGE);
        }
        if (c.code() != null && store.codeTaken(tenantId, c.code(), id)) {
            throw codeTaken();
        }

        // The manufacturer by name: unchanged when it is the same maker, so retyping its case does nothing.
        UUID manufacturerId = null;
        String manufacturerName = null;
        if (c.manufacturerName() != null) {
            if (current.manufacturerName() != null && current.manufacturerName().equalsIgnoreCase(c.manufacturerName())) {
                manufacturerId = current.values().manufacturerId();
                manufacturerName = current.manufacturerName();
            } else {
                ItemStore.Manufacturer m = masters.manufacturer(c.manufacturerName());
                manufacturerId = m.id();
                manufacturerName = m.name();
            }
        }

        ItemStore.Values next = new ItemStore.Values(c.code(), c.name(), c.printName(), c.brand(), c.genericName(),
                c.composition(), manufacturerId, c.dosageForm(), c.packType(), c.packQuantity(), c.packLabel(),
                schedule, c.rxRequired(), c.hsnCode(), c.active(), c.marketedBy());
        Map<String, Object> before = auditValues(current.values(), current.manufacturerName());
        Map<String, Object> after = auditValues(next, manufacturerName);
        ItemStore.Groups groups = groupChange == null ? current.groups() : groups(current.groups(), groupChange);
        putGroups(before, current.groups());
        putGroups(after, groups);
        before.keySet().removeIf(k -> Objects.equals(before.get(k), after.get(k)));
        after.keySet().retainAll(before.keySet());
        if (before.isEmpty()) {
            // Nothing changed: no new version, no audit entry.
            return detail(current, schedules);
        }

        try {
            store.update(tenantId, id, next, userId, now);
            store.updateGroups(tenantId, id, groups);
        } catch (DuplicateKeyException e) {
            throw codeTaken(); // another save took the code between the check and the update
        }
        audit.record(AuditEvent.of(AuditAction.UPDATE, AuditEntity.ITEM, id, "Changed medicine " + c.name())
                .before(before).after(after));
        masters.brand(c.brand(), manufacturerId, c.marketedBy());
        if (c.composition() != null && (fromReference || !"MANUAL".equals(current.source()))) {
            // Free text typed by hand has no known shape and would put noise in the salt master.
            masters.composition(c.composition());
        }
        return detail(store.find(tenantId, id, false).orElseThrow(ItemEditService::notFound), schedules);
    }

    private ItemStore.Groups groups(ItemStore.Groups now, GroupChange c) {
        return new ItemStore.Groups(
                group(CategoryService.KIND_CATEGORY, now.category(), c.categoryId(), c.categoryName()),
                group(CategoryService.KIND_THERAPEUTIC_CLASS, now.therapeuticClass(), c.therapeuticClassId(),
                        c.therapeuticClassName()),
                packUnit(now.packUnit(), c.packUnitId(), c.packUnitName()));
    }

    /** The group a medicine already has may stay even when it was made inactive since. */
    private Named group(String kind, Named now, UUID id, String name) {
        if (id == null && name == null) {
            return null;
        }
        if (now != null && (id != null ? now.id().equals(id) : now.name().equalsIgnoreCase(name))) {
            return now;
        }
        CategoryStore.Row row = masters.activeGroup(kind, id != null ? id : masters.category(kind, name));
        return new Named(row.id(), row.name());
    }

    /** Purchases, opening stock and the HSN summary count in the pack unit, so it can be set once but not changed. */
    private UnitRef packUnit(UnitRef now, UUID id, String name) {
        if (now != null) {
            if (id != null ? now.id().equals(id) : now.name().equalsIgnoreCase(name)) {
                return now;
            }
            throw new MarunthagamException(HttpStatus.CONFLICT, "CATALOG_ITEM_UNIT_FIXED",
                    "The pack unit is already set. Stock and purchases count in it, so it can't be changed.");
        }
        if (id == null && name == null) {
            return null;
        }
        UnitStore.Row row = masters.activeUnit(id != null ? id : masters.unit(name));
        return new UnitRef(row.id(), row.values().code(), row.values().name());
    }

    private static void putGroups(Map<String, Object> m, ItemStore.Groups g) {
        m.put("category", g.category() == null ? null : g.category().name());
        m.put("therapeuticClass", g.therapeuticClass() == null ? null : g.therapeuticClass().name());
        m.put("packUnit", g.packUnit() == null ? null : g.packUnit().code());
    }

    /** Audit view of the values: the manufacturer by name, the pack quantity as plain text. */
    static Map<String, Object> auditValues(ItemStore.Values v, String manufacturerName) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("code", v.code());
        m.put("name", v.name());
        m.put("printName", v.printName());
        m.put("brand", v.brand());
        m.put("genericName", v.genericName());
        m.put("composition", v.composition());
        m.put("manufacturer", manufacturerName);
        m.put("marketedBy", v.marketedBy());
        m.put("dosageForm", v.dosageForm());
        m.put("packType", v.packType());
        m.put("packQuantity", plain(v.packQuantity()));
        m.put("packLabel", v.packLabel());
        m.put("schedule", v.schedule());
        m.put("rxRequired", v.rxRequired());
        m.put("hsnCode", v.hsnCode());
        m.put("active", v.active());
        return m;
    }

    /** The detail as the API shows it; shared with the discontinuation endpoints, which answer with the saved medicine. */
    static ItemDetail detail(ItemStore.Detail d, List<String[]> schedules) {
        ItemStore.Values v = d.values();
        ItemStore.Discontinuation flag = d.discontinuation();
        String label = v.schedule() == null ? null : schedules.stream().filter(s -> s[0].equals(v.schedule()))
                .map(s -> s[1]).findFirst().orElse(v.schedule());
        return new ItemDetail(d.id(), v.code(), v.name(), v.printName(), v.brand(), v.genericName(), v.composition(),
                v.manufacturerId(), d.manufacturerName(), v.dosageForm(), v.packType(), plain(v.packQuantity()),
                v.packLabel(), v.schedule(), label, v.rxRequired(), v.hsnCode(), d.source(), v.active(),
                flag == null ? null : flag.at(), flag == null ? null : flag.reason(),
                flag == null || flag.replacementId() == null ? null
                        : new ReplacementItem(flag.replacementId(), flag.replacementName()),
                d.createdAt(), d.updatedAt(), d.version(), d.mergedIntoId(), d.mergedIntoName(), d.mergedAt(), v.marketedBy(),
                d.groups().category(), d.groups().therapeuticClass(), d.groups().packUnit());
    }

    private static String plain(BigDecimal n) {
        return n == null ? null : n.stripTrailingZeros().toPlainString();
    }

    static MarunthagamException notFound() {
        return new MarunthagamException(HttpStatus.NOT_FOUND, "CATALOG_ITEM_NOT_FOUND", "This medicine doesn't exist.");
    }

    private static MarunthagamException codeTaken() {
        return new MarunthagamException(HttpStatus.CONFLICT, "CATALOG_ITEM_CODE_TAKEN",
                ItemFieldRules.CODE_TAKEN_MESSAGE);
    }
}
