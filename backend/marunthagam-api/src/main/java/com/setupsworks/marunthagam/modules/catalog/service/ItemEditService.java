package com.setupsworks.marunthagam.modules.catalog.service;

import java.math.BigDecimal;
import java.time.Clock;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

import com.setupsworks.marunthagam.common.error.ErrorKind;
import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.modules.audit.api.AuditAction;
import com.setupsworks.marunthagam.modules.audit.api.AuditEntity;
import com.setupsworks.marunthagam.modules.audit.api.AuditEvent;
import com.setupsworks.marunthagam.modules.audit.api.AuditRecorder;
import com.setupsworks.marunthagam.modules.catalog.domain.Category;
import com.setupsworks.marunthagam.modules.catalog.domain.Item;
import com.setupsworks.marunthagam.modules.catalog.domain.ItemDetails;
import com.setupsworks.marunthagam.modules.catalog.domain.ItemGroups;
import com.setupsworks.marunthagam.modules.catalog.domain.Manufacturer;
import com.setupsworks.marunthagam.modules.catalog.domain.Unit;
import com.setupsworks.marunthagam.modules.catalog.dto.request.ItemClassificationRequest;
import com.setupsworks.marunthagam.modules.catalog.dto.request.UpdateItemRequest;
import com.setupsworks.marunthagam.modules.catalog.dto.response.ItemFormOptionsResponse;
import com.setupsworks.marunthagam.modules.catalog.dto.response.ItemResponse;
import com.setupsworks.marunthagam.modules.catalog.mapper.ItemMapper;
import com.setupsworks.marunthagam.modules.catalog.repository.ItemRepository;
import com.setupsworks.marunthagam.modules.catalog.repository.ManufacturerRepository;
import com.setupsworks.marunthagam.security.TenantContext;

import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * One medicine: read it and change it on the Edit medicine page (/masters/items/[id]/edit, CAT-01). The controller
 * checks the permission. Updates are optimistic (If-Match = version) and audited with the changed values before and
 * after (rule 10). A medicine is never deleted here: it is made inactive (catalog rule 3).
 */
@Service
public class ItemEditService {

    /** The unique index on the code. */
    static final String CODE_INDEX = "ux_item_tenant_code";

    private final ItemRepository items;
    private final ManufacturerRepository companies;
    private final DrugScheduleList schedules;
    private final ItemMastersService masters;
    private final ItemMapper mapper;
    private final AuditRecorder audit;
    private final Clock clock;

    ItemEditService(ItemRepository items, ManufacturerRepository companies, DrugScheduleList schedules,
            ItemMastersService masters, ItemMapper mapper, AuditRecorder audit, Clock clock) {
        this.items = items;
        this.companies = companies;
        this.schedules = schedules;
        this.masters = masters;
        this.mapper = mapper;
        this.audit = audit;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public ItemResponse get(UUID id) {
        return response(items.findByTenantIdAndId(TenantContext.requireTenantId(), id)
                .orElseThrow(ItemTexts::notFound));
    }

    @Transactional(readOnly = true)
    public ItemFormOptionsResponse formOptions() {
        UUID tenantId = TenantContext.requireTenantId();
        return new ItemFormOptionsResponse(companies.findActive(tenantId).stream().map(mapper::toOption).toList(),
                items.findDosageForms(tenantId), schedules.options());
    }

    /**
     * Saves the medicine and adds the masters it names that don't exist yet ({@link ItemMastersService}). With a
     * {@code referenceId} the medicine reference filled the form, so its composition can be read into salts.
     */
    @Transactional
    public ItemResponse update(UUID id, UpdateItemRequest request, long version) {
        UUID tenantId = TenantContext.requireTenantId();
        Item item = items.findForUpdate(tenantId, id).orElseThrow(ItemTexts::notFound);
        if (item.getMergedIntoId() != null) {
            throw new MarunthagamException(ErrorKind.CONFLICT, "CATALOG_ITEM_MERGED", ItemMergeService.MERGED_MESSAGE);
        }
        if (item.getVersion() != version) {
            throw ItemTexts.changedByOther();
        }
        String schedule = ItemTexts.text(request.schedule());
        if (schedule != null) {
            schedule = schedule.toUpperCase(Locale.ROOT);
            if (!schedules.contains(schedule)) {
                throw ItemTexts.scheduleUnknown();
            }
        }
        BigDecimal packQuantity = ItemTexts.number(request.packQuantity());
        if (packQuantity != null && packQuantity.signum() <= 0) {
            throw ItemTexts.packQuantityInvalid();
        }
        String code = ItemTexts.text(request.code());
        if (code != null && items.codeTaken(tenantId, code, id)) {
            throw ItemTexts.codeTaken();
        }

        ItemDetails next = new ItemDetails(code, ItemTexts.text(request.name()), ItemTexts.text(request.printName()),
                ItemTexts.text(request.brand()), ItemTexts.text(request.genericName()),
                ItemTexts.text(request.composition()),
                manufacturer(item.getManufacturer(), ItemTexts.text(request.manufacturerName())),
                ItemTexts.text(request.dosageForm()), ItemTexts.text(request.packType()), packQuantity,
                ItemTexts.text(request.packLabel()), schedule, request.rxRequired(), ItemTexts.text(request.hsnCode()),
                request.active(), ItemTexts.text(request.marketedBy()));
        ItemGroups groups = request.classification() == null ? item.groups()
                : groups(item.groups(), request.classification());
        Map<String, Object> before = ItemTexts.auditValues(item.details());
        before.putAll(ItemTexts.auditValues(item.groups()));
        Map<String, Object> after = ItemTexts.auditValues(next);
        after.putAll(ItemTexts.auditValues(groups));
        before.keySet().removeIf(k -> Objects.equals(before.get(k), after.get(k)));
        after.keySet().retainAll(before.keySet());
        if (before.isEmpty()) {
            return response(item); // nothing changed: no new version, no audit entry
        }

        item.change(next, groups, TenantContext.userId().orElse(null), clock.instant());
        save(item);
        audit.record(AuditEvent.of(AuditAction.UPDATE, AuditEntity.ITEM, id, "Changed medicine " + next.name())
                .before(before).after(after));
        masters.brand(next.brand(), next.manufacturer(), next.marketedBy());
        boolean fromReference = ItemTexts.text(request.referenceId()) != null
                || !Item.SOURCE_MANUAL.equals(item.getSource());
        if (next.composition() != null && fromReference) {
            // Free text typed by hand has no known shape and would put noise in the salt master.
            masters.composition(next.composition());
        }
        return response(item);
    }

    /** By name: unchanged when it is the same maker, so retyping its case does nothing. */
    private Manufacturer manufacturer(Manufacturer now, String name) {
        if (name == null) {
            return null;
        }
        return now != null && now.getName().equalsIgnoreCase(name) ? now : masters.manufacturer(name);
    }

    private ItemGroups groups(ItemGroups now, ItemClassificationRequest c) {
        return new ItemGroups(
                group(CategoryService.KIND_CATEGORY, now.category(), c.categoryId(), ItemTexts.text(c.categoryName())),
                group(CategoryService.KIND_THERAPEUTIC_CLASS, now.therapeuticClass(), c.therapeuticClassId(),
                        ItemTexts.text(c.therapeuticClassName())),
                packUnit(now.packUnit(), c.packUnitId(), ItemTexts.text(c.packUnitName())));
    }

    /** The group a medicine already has may stay even when it was made inactive since. */
    private Category group(String kind, Category now, UUID id, String name) {
        if (now != null && (id != null ? now.getId().equals(id) : now.getName().equalsIgnoreCase(name))) {
            return now;
        }
        return masters.group(kind, id, name);
    }

    /** Purchases, opening stock and the HSN summary count in the pack unit, so it can be set once but not changed. */
    private Unit packUnit(Unit now, UUID id, String name) {
        if (now == null) {
            return masters.unit(id, name);
        }
        if (id != null ? now.getId().equals(id) : now.getName().equalsIgnoreCase(name)) {
            return now;
        }
        throw new MarunthagamException(ErrorKind.CONFLICT, "CATALOG_ITEM_UNIT_FIXED",
                "The pack unit is already set. Stock and purchases count in it, so it can't be changed.");
    }

    /** Writes at once, so a code another save took since the check is answered here. */
    private void save(Item item) {
        try {
            items.saveAndFlush(item);
        } catch (DataIntegrityViolationException e) {
            if (String.valueOf(e.getMostSpecificCause().getMessage()).contains(CODE_INDEX)) {
                throw ItemTexts.codeTaken();
            }
            throw e;
        }
    }

    private ItemResponse response(Item item) {
        return mapper.toResponse(item, schedules.label(item.getSchedule()));
    }
}
