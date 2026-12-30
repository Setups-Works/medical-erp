package com.setupsworks.marunthagam.modules.catalog.service;

import java.time.Clock;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

import com.setupsworks.marunthagam.common.error.ErrorKind;
import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.modules.audit.api.AuditAction;
import com.setupsworks.marunthagam.modules.audit.api.AuditEntity;
import com.setupsworks.marunthagam.modules.audit.api.AuditEvent;
import com.setupsworks.marunthagam.modules.audit.api.AuditRecorder;
import com.setupsworks.marunthagam.modules.catalog.domain.Category;
import com.setupsworks.marunthagam.modules.catalog.domain.CompositionLine;
import com.setupsworks.marunthagam.modules.catalog.domain.CompositionText;
import com.setupsworks.marunthagam.modules.catalog.domain.Salt;
import com.setupsworks.marunthagam.modules.catalog.domain.Unit;
import com.setupsworks.marunthagam.modules.catalog.repository.CategoryRepository;
import com.setupsworks.marunthagam.modules.catalog.repository.ItemStore;
import com.setupsworks.marunthagam.modules.catalog.repository.UnitRepository;
import com.setupsworks.marunthagam.modules.tenancy.api.LookupLists;
import com.setupsworks.marunthagam.security.PermissionChecker;
import com.setupsworks.marunthagam.security.TenantContext;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Finds or adds the masters a medicine names (Add and Edit medicine, CAT-24): category, therapeutic class, pack unit, company,
 * brand, salts and composition. Always inside the medicine's own transaction, so a refused medicine leaves nothing
 * behind. An existing row is used as it is and never changed; every added row is audited like one added on its own page.
 */
@Service
public class ItemMastersService {

    private static final int SALT_NAME_MAX = 150;

    private final CategoryRepository categories;
    private final CategoryService categoryService;
    private final UnitRepository units;
    private final UnitService unitService;
    private final BrandService brands;
    private final SaltService salts;
    private final CompositionService compositions;
    private final LookupLists lookups;
    private final ItemStore items;
    private final PermissionChecker permissions;
    private final AuditRecorder audit;
    private final Clock clock;

    ItemMastersService(CategoryRepository categories, CategoryService categoryService, UnitRepository units,
            UnitService unitService, BrandService brands, SaltService salts, CompositionService compositions,
            LookupLists lookups, ItemStore items, PermissionChecker permissions, AuditRecorder audit, Clock clock) {
        this.categories = categories;
        this.categoryService = categoryService;
        this.units = units;
        this.unitService = unitService;
        this.brands = brands;
        this.salts = salts;
        this.compositions = compositions;
        this.lookups = lookups;
        this.items = items;
        this.permissions = permissions;
        this.audit = audit;
        this.clock = clock;
    }

    /** The group of this kind with this name at either level, or a new top-level one. */
    @Transactional(propagation = Propagation.MANDATORY)
    public UUID category(String kind, String rawName) {
        tenant(); // checks the permission
        return categoryService.findOrAdd(kind, rawName).getId();
    }

    /** The unit with this name or code, or a new whole-number one with a code made from the name. */
    @Transactional(propagation = Propagation.MANDATORY)
    public UUID unit(String rawName) {
        tenant(); // checks the permission
        return unitService.findOrAdd(rawName).getId();
    }

    /** A chosen group: it must be the business's own, of this kind and active. */
    @Transactional(propagation = Propagation.MANDATORY)
    public Category activeGroup(String kind, UUID id) {
        boolean isClass = CategoryService.KIND_THERAPEUTIC_CLASS.equals(kind);
        return categories.findByTenantIdAndId(tenant(), id).filter(c -> c.getKind().equals(kind) && c.isActive())
                .orElseThrow(() -> new MarunthagamException(ErrorKind.INVALID,
                        isClass ? "CATALOG_CLASS_NOT_FOUND" : "CATALOG_CATEGORY_NOT_FOUND",
                        isClass ? "Choose one of your active therapeutic classes." : "Choose one of your active categories."));
    }

    /** A chosen unit: it must be the business's own and active. */
    @Transactional(propagation = Propagation.MANDATORY)
    public Unit activeUnit(UUID id) {
        return units.findByTenantIdAndId(tenant(), id).filter(Unit::isActive)
                .orElseThrow(() -> new MarunthagamException(ErrorKind.INVALID, "CATALOG_UNIT_NOT_FOUND",
                        "Choose one of your active units."));
    }

    /** The company that makes the medicine. */
    @Transactional(propagation = Propagation.MANDATORY)
    public ItemStore.Manufacturer manufacturer(String name) {
        return company(name, false);
    }

    /** Adds the brand with its companies unless the name is already there. {@code marketedBy} may be null. */
    @Transactional(propagation = Propagation.MANDATORY)
    public void brand(String rawName, UUID manufacturerId, String marketedBy) {
        tenant(); // checks the permission, also when there is nothing to add
        UUID marketerId = marketedBy == null ? null : company(marketedBy, true).id();
        if (rawName != null) {
            brands.addIfMissing(rawName, manufacturerId, marketerId);
        }
    }

    /**
     * Adds the salts of a composition text, and the composition itself when every salt is active and has a strength in a
     * known unit. Text Marunthagam can't read that way still stays on the medicine as it was typed.
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public void composition(String text) {
        tenant(); // checks the permission
        Map<String, String> codes = lookups.options(SaltService.UNIT_LIST).stream()
                .collect(Collectors.toMap(u -> u.label().toLowerCase(Locale.ROOT), LookupLists.LookupItem::code, (a, b) -> a));
        List<CompositionText.Part> parts = CompositionText.parse(text, codes);
        List<CompositionLine> lines = new ArrayList<>();
        Set<UUID> seen = new HashSet<>();
        boolean complete = !parts.isEmpty() && parts.size() <= CompositionService.MAX_LINES;
        for (CompositionText.Part p : parts) {
            if (p.salt().length() > SALT_NAME_MAX) {
                complete = false;
                continue;
            }
            Salt salt = salts.findOrAdd(p.salt());
            if (!salt.isActive() || p.strength() == null || !seen.add(salt.getId())) {
                complete = false;
                continue;
            }
            lines.add(new CompositionLine(salt, p.strength(), p.unitCode()));
        }
        if (complete) {
            compositions.addIfMissing(lines);
        }
    }

    private ItemStore.Manufacturer company(String name, boolean marketer) {
        ItemStore.Manufacturer m = marketer ? items.findOrAddMarketer(tenant(), name, user(), clock.instant())
                : items.findOrAddManufacturer(tenant(), name, user(), clock.instant());
        if (m.created()) {
            audit.record(AuditEvent.of(AuditAction.CREATE, AuditEntity.MANUFACTURER, m.id(),
                    "Added " + (marketer ? "marketer " : "manufacturer ") + m.name()).after(Map.of("name", m.name())));
        }
        return m;
    }

    private UUID tenant() {
        permissions.require(ItemEditService.MANAGE);
        return TenantContext.requireTenantId();
    }

    private static UUID user() {
        return TenantContext.userId().orElse(null);
    }
}
