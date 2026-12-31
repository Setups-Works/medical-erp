package com.setupsworks.marunthagam.modules.catalog.service;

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
import com.setupsworks.marunthagam.modules.catalog.domain.Category;
import com.setupsworks.marunthagam.modules.catalog.domain.CompositionLine;
import com.setupsworks.marunthagam.modules.catalog.domain.CompositionText;
import com.setupsworks.marunthagam.modules.catalog.domain.Manufacturer;
import com.setupsworks.marunthagam.modules.catalog.domain.Salt;
import com.setupsworks.marunthagam.modules.catalog.domain.Unit;
import com.setupsworks.marunthagam.modules.catalog.repository.CategoryRepository;
import com.setupsworks.marunthagam.modules.catalog.repository.UnitRepository;
import com.setupsworks.marunthagam.modules.tenancy.api.LookupLists;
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
    private final ManufacturerService companies;

    ItemMastersService(CategoryRepository categories, CategoryService categoryService, UnitRepository units,
            UnitService unitService, BrandService brands, SaltService salts, CompositionService compositions,
            LookupLists lookups, ManufacturerService companies) {
        this.categories = categories;
        this.categoryService = categoryService;
        this.units = units;
        this.unitService = unitService;
        this.brands = brands;
        this.salts = salts;
        this.compositions = compositions;
        this.lookups = lookups;
        this.companies = companies;
    }

    /** The chosen group (it must be the business's own, of this kind and active), or the named one, added when new. */
    @Transactional(propagation = Propagation.MANDATORY)
    public Category group(String kind, UUID id, String name) {
        if (id == null) {
            return name == null ? null : categoryService.findOrAdd(kind, name);
        }
        boolean isClass = CategoryService.KIND_THERAPEUTIC_CLASS.equals(kind);
        return categories.findByTenantIdAndId(TenantContext.requireTenantId(), id)
                .filter(c -> c.getKind().equals(kind) && c.isActive())
                .orElseThrow(() -> new MarunthagamException(ErrorKind.INVALID,
                        isClass ? "CATALOG_CLASS_NOT_FOUND" : "CATALOG_CATEGORY_NOT_FOUND",
                        isClass ? "Choose one of your active therapeutic classes." : "Choose one of your active categories."));
    }

    /** The chosen unit (it must be the business's own and active), or the one with this name or code, added when new. */
    @Transactional(propagation = Propagation.MANDATORY)
    public Unit unit(UUID id, String name) {
        if (id == null) {
            return name == null ? null : unitService.findOrAdd(name);
        }
        return units.findByTenantIdAndId(TenantContext.requireTenantId(), id).filter(Unit::isActive)
                .orElseThrow(() -> new MarunthagamException(ErrorKind.INVALID, "CATALOG_UNIT_NOT_FOUND",
                        "Choose one of your active units."));
    }

    /** The company that makes the medicine. */
    @Transactional(propagation = Propagation.MANDATORY)
    public Manufacturer manufacturer(String name) {
        return companies.findOrAdd(name, false);
    }

    /** Adds the marketer and the brand with its companies unless the names are already there. All may be null. */
    @Transactional(propagation = Propagation.MANDATORY)
    public void brand(String rawName, Manufacturer manufacturer, String marketedBy) {
        UUID marketerId = marketedBy == null ? null : companies.findOrAdd(marketedBy, true).getId();
        if (rawName != null) {
            brands.addIfMissing(rawName, manufacturer == null ? null : manufacturer.getId(), marketerId);
        }
    }
    /**
     * Adds the salts of a composition text, and the composition itself when every salt is active and has a strength in a
     * known unit. Text Marunthagam can't read that way still stays on the medicine as it was typed.
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public void composition(String text) {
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
}
