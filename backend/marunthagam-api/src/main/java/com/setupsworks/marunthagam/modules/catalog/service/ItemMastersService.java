package com.setupsworks.marunthagam.modules.catalog.service;

import java.time.Clock;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.modules.audit.api.AuditAction;
import com.setupsworks.marunthagam.modules.audit.api.AuditEntity;
import com.setupsworks.marunthagam.modules.audit.api.AuditEvent;
import com.setupsworks.marunthagam.modules.audit.api.AuditRecorder;
import com.setupsworks.marunthagam.modules.catalog.domain.CompositionText;
import com.setupsworks.marunthagam.modules.catalog.repository.BrandStore;
import com.setupsworks.marunthagam.modules.catalog.repository.CategoryStore;
import com.setupsworks.marunthagam.modules.catalog.repository.ItemStore;
import com.setupsworks.marunthagam.modules.catalog.repository.SaltStore;
import com.setupsworks.marunthagam.modules.catalog.repository.UnitStore;
import com.setupsworks.marunthagam.security.PermissionChecker;
import com.setupsworks.marunthagam.security.TenantContext;

import org.springframework.http.HttpStatus;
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
    private static final int UNIT_CODE_MAX = 10;

    private final CategoryStore categories;
    private final UnitStore units;
    private final BrandStore brands;
    private final SaltStore salts;
    private final ItemStore items;
    private final PermissionChecker permissions;
    private final AuditRecorder audit;
    private final Clock clock;

    ItemMastersService(CategoryStore categories, UnitStore units, BrandStore brands, SaltStore salts, ItemStore items,
            PermissionChecker permissions, AuditRecorder audit, Clock clock) {
        this.categories = categories;
        this.units = units;
        this.brands = brands;
        this.salts = salts;
        this.items = items;
        this.permissions = permissions;
        this.audit = audit;
        this.clock = clock;
    }

    /** The group of this kind with this name at either level, or a new top-level one. */
    @Transactional(propagation = Propagation.MANDATORY)
    public UUID category(String kind, String rawName) {
        UUID tenantId = tenant();
        String name = BrandService.tidy(rawName);
        boolean isClass = CategoryService.KIND_THERAPEUTIC_CLASS.equals(kind);
        Optional<CategoryStore.Row> existing = categories.byName(tenantId, kind, name);
        if (existing.isEmpty()) {
            Optional<UUID> added = categories.insertIfNew(tenantId, kind, name, user(), clock.instant());
            if (added.isPresent()) {
                audit.record(AuditEvent.of(AuditAction.CREATE, AuditEntity.ITEM_CATEGORY, added.get(),
                        "Added " + (isClass ? "therapeutic class " : "category ") + name)
                        .after(Map.of("name", name, "kind", kind)));
                return added.get();
            }
            existing = categories.byName(tenantId, kind, name); // someone else added it just now
        }
        CategoryStore.Row row = existing.orElseThrow();
        if (!row.active()) {
            throw inactive(isClass ? "CATALOG_CLASS_INACTIVE" : "CATALOG_CATEGORY_INACTIVE", row.name());
        }
        return row.id();
    }

    /** The unit with this name or code, or a new whole-number one with a code made from the name. */
    @Transactional(propagation = Propagation.MANDATORY)
    public UUID unit(String rawName) {
        UUID tenantId = tenant();
        String name = UnitService.tidyName(rawName);
        String letters = name.toUpperCase(Locale.ROOT).replaceAll("[^A-Z0-9]", "");
        if (letters.isEmpty()) {
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "CATALOG_UNIT_NAME_INVALID",
                    "Use letters or digits in the unit name.");
        }
        Optional<UnitStore.Row> existing = units.byNameOrCode(tenantId, name);
        for (int n = 1; existing.isEmpty() && n <= 99; n++) {
            // The code may belong to a unit with another name: STRIP, then STRIP2, STRIP3...
            String suffix = n == 1 ? "" : String.valueOf(n);
            String code = letters.substring(0, Math.min(letters.length(), UNIT_CODE_MAX - suffix.length())) + suffix;
            Optional<UUID> added = units.insertIfNew(tenantId, new UnitStore.Values(code, name, false, true), user(),
                    clock.instant());
            if (added.isPresent()) {
                audit.record(AuditEvent.of(AuditAction.CREATE, AuditEntity.UNIT, added.get(), "Added unit " + name)
                        .after(Map.of("code", code, "name", name, "allowsDecimal", false, "active", true)));
                return added.get();
            }
            existing = units.byNameOrCode(tenantId, name);
        }
        UnitStore.Row row = existing.orElseThrow(() -> new MarunthagamException(HttpStatus.CONFLICT, "CATALOG_UNIT_CODE_TAKEN",
                "Add this unit under Units first: its short code is already used."));
        if (!row.values().active()) {
            throw inactive("CATALOG_UNIT_INACTIVE", row.values().name());
        }
        return row.id();
    }

    /** A chosen group: it must be the business's own, of this kind and active. */
    @Transactional(propagation = Propagation.MANDATORY)
    public CategoryStore.Row activeGroup(String kind, UUID id) {
        boolean isClass = CategoryService.KIND_THERAPEUTIC_CLASS.equals(kind);
        return categories.find(tenant(), id, false).filter(c -> c.kind().equals(kind) && c.active())
                .orElseThrow(() -> new MarunthagamException(HttpStatus.BAD_REQUEST,
                        isClass ? "CATALOG_CLASS_NOT_FOUND" : "CATALOG_CATEGORY_NOT_FOUND",
                        isClass ? "Choose one of your active therapeutic classes." : "Choose one of your active categories."));
    }

    /** A chosen unit: it must be the business's own and active. */
    @Transactional(propagation = Propagation.MANDATORY)
    public UnitStore.Row activeUnit(UUID id) {
        return units.find(tenant(), id, false).filter(u -> u.values().active())
                .orElseThrow(() -> new MarunthagamException(HttpStatus.BAD_REQUEST, "CATALOG_UNIT_NOT_FOUND",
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
        UUID tenantId = tenant();
        UUID marketerId = marketedBy == null ? null : company(marketedBy, true).id();
        if (rawName == null) {
            return;
        }
        String name = BrandService.tidy(rawName);
        UUID maker = activeCompany(tenantId, manufacturerId);
        UUID marketer = activeCompany(tenantId, marketerId);
        brands.insertIfNew(tenantId, new BrandStore.Values(name, maker, marketer, true), user(), clock.instant())
                .ifPresent(id -> {
                    Map<String, Object> after = new HashMap<>();
                    after.put("name", name);
                    after.put("active", true);
                    brands.find(tenantId, id, false).ifPresent(b -> {
                        if (b.manufacturerName() != null) {
                            after.put("manufacturer", b.manufacturerName());
                        }
                        if (b.marketerName() != null) {
                            after.put("marketer", b.marketerName());
                        }
                    });
                    audit.record(AuditEvent.of(AuditAction.CREATE, AuditEntity.BRAND, id, "Added brand " + name)
                            .after(after));
                });
    }

    /**
     * Adds the salts of a composition text, and the composition itself when every salt is active and has a strength in a
     * known unit. Text Marunthagam can't read that way still stays on the medicine as it was typed.
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public void composition(String text) {
        UUID tenantId = tenant();
        List<String[]> unitList = salts.units();
        Map<String, String> codes = unitList.stream()
                .collect(Collectors.toMap(u -> u[1].toLowerCase(Locale.ROOT), u -> u[0], (a, b) -> a));
        Map<String, String> labels = unitList.stream().collect(Collectors.toMap(u -> u[0], u -> u[1]));
        List<CompositionText.Part> parts = CompositionText.parse(text, codes);
        List<SaltStore.NewLine> lines = new ArrayList<>();
        List<String> words = new ArrayList<>();
        Set<UUID> seen = new HashSet<>();
        boolean complete = !parts.isEmpty() && parts.size() <= CompositionService.MAX_LINES;
        for (CompositionText.Part p : parts) {
            if (p.salt().length() > SALT_NAME_MAX) {
                complete = false;
                continue;
            }
            SaltStore.SaltRow salt = salt(tenantId, p.salt());
            if (!salt.active() || p.strength() == null || !seen.add(salt.id())) {
                complete = false;
                continue;
            }
            lines.add(new SaltStore.NewLine(salt.id(), p.strength(), p.unitCode()));
            words.add(salt.name() + " " + p.strength().stripTrailingZeros().toPlainString() + " "
                    + labels.get(p.unitCode()));
        }
        if (!complete) {
            return;
        }
        String name = words.stream().sorted(String.CASE_INSENSITIVE_ORDER).collect(Collectors.joining(" + "));
        salts.insertCompositionIfNew(tenantId, CompositionService.key(lines), lines, user(), clock.instant())
                .ifPresent(id -> audit.record(AuditEvent.of(AuditAction.CREATE, AuditEntity.COMPOSITION, id,
                        "Added composition " + name).after(Map.of("composition", name))));
    }

    private SaltStore.SaltRow salt(UUID tenantId, String name) {
        salts.insertSaltIfNew(tenantId, name, user(), clock.instant()).ifPresent(id -> audit.record(
                AuditEvent.of(AuditAction.CREATE, AuditEntity.SALT, id, "Added salt " + name).after(Map.of("name", name))));
        return salts.saltByName(tenantId, name).orElseThrow();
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

    /** A new brand never points at an inactive company (the Brand page's rule). */
    private UUID activeCompany(UUID tenantId, UUID id) {
        return id == null ? null
                : brands.maker(tenantId, id).filter(BrandStore.Maker::active).map(BrandStore.Maker::id).orElse(null);
    }

    private UUID tenant() {
        permissions.require(ItemEditService.MANAGE);
        return TenantContext.requireTenantId();
    }

    private static UUID user() {
        return TenantContext.userId().orElse(null);
    }

    private static MarunthagamException inactive(String code, String name) {
        return new MarunthagamException(HttpStatus.BAD_REQUEST, code,
                name + " is in your list but inactive. Make it active first, or choose another.");
    }
}
